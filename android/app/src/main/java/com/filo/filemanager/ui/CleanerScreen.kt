package com.filo.filemanager.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.filo.filemanager.*
import com.filo.filemanager.R
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import java.io.File

@Composable
fun CleanerScreen(
    state: AppState,
    onAction: (AppAction) -> Unit,
    snackbarHostState: SnackbarHostState,
    onNavigateToCategory: ((String) -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val haptics = com.filo.filemanager.haptics.rememberHapticsController { state.haptics }
    var showPowerTools by remember { mutableStateOf(false) }
    var showAnalyzer by remember { mutableStateOf(false) }

    if (showAnalyzer) {
        FolderAnalyzerScreen(onClose = { showAnalyzer = false })
        return
    }

    BackHandler(enabled = true) {
        if (state.cleanerSelectedFiles.isNotEmpty()) {
            onAction(AppAction.ClearCleanerSelection)
        } else if (state.currentCleanerCategory != null) {
            onAction(AppAction.SetCleanerCategory(null))
        } else {
            onAction(AppAction.SetCleanerScreenVisible(false))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .navigationBarsPadding()
    ) {
        val data = state.cleanerData

        if (data != null) {
            if (state.currentCleanerCategory == null) {
                val freeGb = data.freeStorageBytes.toFloat() / (1024f * 1024f * 1024f)
                Column(modifier = Modifier.fillMaxSize()) {
                    OrionTopBar(
                        title = stringResource(R.string.cleaner_title),
                        subtitle = stringResource(R.string.cleaner_gb_available, "%.1f".format(freeGb)),
                        onBack = { onAction(AppAction.SetCleanerScreenVisible(false)) },
                        actions = {
                            IconButton(onClick = { haptics.tap(); showPowerTools = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.Handyman,
                                    contentDescription = "Power Tools",
                                    tint = colors.text
                                )
                            }
                            OrionSettingsAndTrashActions(
                                onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                                onTrashClick = {
                                    haptics.tap()
                                    onAction(AppAction.SetTrashScreenVisible(true))
                                },
                                trashBadgeCount = state.trashFiles.size
                            )
                        }
                    )

                    OrionStorageOverview(
                        data = data,
                        onCategoryClick = { categoryName ->
                            haptics.cleaner()
                            val filterKey = when (categoryName.lowercase()) {
                                "documents", "docs", "doc" -> "doc"
                                "images", "image" -> "image"
                                "videos", "video" -> "video"
                                "audio", "music" -> "audio"
                                "apps", "app", "apk" -> "apk"
                                "downloads", "download" -> "download"
                                "archives", "archive" -> "archive"
                                "duplicates", "duplicate" -> "duplicates"
                                "large files", "large", "other files", "other" -> "large"
                                "empty folders", "empty_folders" -> "empty_folders"
                                else -> categoryName.lowercase()
                            }
                            if (onNavigateToCategory != null) {
                                onNavigateToCategory(filterKey)
                            } else {
                                onAction(AppAction.SetCleanerCategory(categoryName))
                            }
                        },
                        onManageClick = {
                            val intent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                            try {
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                val fallback = Intent(Settings.ACTION_SETTINGS)
                                try { context.startActivity(fallback) } catch (_: Exception) {}
                            }
                        }
                    )
                }
            } else {
                val categoryData = when (state.currentCleanerCategory?.lowercase()) {
                    "documents", "docs", "doc" -> data.documents
                    "images", "image" -> data.images
                    "videos", "video" -> data.videos
                    "audio", "music" -> data.audio
                    "apps", "app", "apk" -> data.apps
                    "archives", "archive" -> data.archives
                    "downloads", "download" -> data.downloads
                    "large files", "large", "other files", "other" -> data.large
                    "duplicates", "duplicate" -> data.duplicates
                    "empty folders", "empty_folders" -> data.emptyFolders
                    else -> null
                }
                if (categoryData != null) {
                    ExpressiveCategoryDetailScreen(
                        categoryKey = state.currentCleanerCategory!!,
                        files = categoryData.files,
                        state = state,
                        onAction = onAction,
                        onBack = { onAction(AppAction.SetCleanerCategory(null)) },
                        onTrashClick = { onAction(AppAction.SetTrashScreenVisible(true)) },
                        onFileClick = { file ->
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    File(file.path)
                                )
                                setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            try { context.startActivity(intent) } catch (_: Exception) {}
                        },
                        onFileMenuClick = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else if (state.cleanerLoading) {
            Column(modifier = Modifier.fillMaxSize()) {
                OrionTopBar(
                    title = stringResource(R.string.cleaner_title),
                    subtitle = stringResource(R.string.cleaner_analyzing),
                    onBack = { onAction(AppAction.SetCleanerScreenVisible(false)) },
                    actions = {
                        OrionSettingsAndTrashActions(
                            onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                            onTrashClick = {
                                haptics.tap()
                                onAction(AppAction.SetTrashScreenVisible(true))
                            },
                            trashBadgeCount = state.trashFiles.size
                        )
                    }
                )
                OrionListSkeleton(rows = 7)
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                OrionTopBar(
                    title = stringResource(R.string.cleaner_title),
                    onBack = { onAction(AppAction.SetCleanerScreenVisible(false)) },
                    actions = {
                        OrionSettingsAndTrashActions(
                            onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                            onTrashClick = {
                                haptics.tap()
                                onAction(AppAction.SetTrashScreenVisible(true))
                            },
                            trashBadgeCount = state.trashFiles.size
                        )
                    }
                )
                OrionEmptyState(
                    icon = Icons.Outlined.CleaningServices,
                    title = stringResource(R.string.cleaner_summary_unavailable),
                    body = stringResource(R.string.cleaner_tap_refresh),
                    accent = ExpressiveColors.OrionAmber,
                    actionLabel = stringResource(R.string.cleaner_scan_storage),
                    onAction = { onAction(AppAction.SetCleanerScreenVisible(true)) }
                )
            }
        }

        if (state.cleanerLoading && data != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.container
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ExpressiveCircularLoader(size = 24.dp, strokeWidth = 3.dp, color = colors.accent)
                        Text(
                            text = stringResource(R.string.cleaner_refreshing),
                            fontFamily = LocalAppFont.current,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text
                        )
                    }
                }
            }
        }

        if (showPowerTools) {
            PowerToolsHubSheet(
                onDismiss = { showPowerTools = false },
                onOpenAnalyzer = { showAnalyzer = true }
            )
        }
    }
}

@Composable
private fun OrionStorageOverview(
    data: CleanerData,
    onCategoryClick: (String) -> Unit,
    onManageClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val usedBytes = (data.totalStorageBytes - data.freeStorageBytes).coerceAtLeast(0L)
    val totalGb = data.totalStorageBytes.toFloat() / (1024f * 1024f * 1024f)
    val usedGb = usedBytes.toFloat() / (1024f * 1024f * 1024f)
    val freeGb = data.freeStorageBytes.toFloat() / (1024f * 1024f * 1024f)
    val freePercent = if (data.totalStorageBytes > 0) (data.freeStorageBytes * 100 / data.totalStorageBytes).toInt() else 0

    val categoryList = listOf(
        StorageBreakdownItem(stringResource(R.string.cat_documents), data.documents.totalSizeBytes, ExpressiveColors.categorySemantic("doc"), Icons.Outlined.Description, "doc"),
        StorageBreakdownItem(stringResource(R.string.cat_images), data.images.totalSizeBytes, ExpressiveColors.categorySemantic("image"), Icons.Outlined.Image, "image"),
        StorageBreakdownItem(stringResource(R.string.cat_videos), data.videos.totalSizeBytes, ExpressiveColors.categorySemantic("video"), Icons.Outlined.VideoFile, "video"),
        StorageBreakdownItem(stringResource(R.string.cat_audio), data.audio.totalSizeBytes, ExpressiveColors.categorySemantic("audio"), Icons.Outlined.AudioFile, "audio"),
        StorageBreakdownItem(stringResource(R.string.cat_apps), data.apps.totalSizeBytes, ExpressiveColors.categorySemantic("apk"), Icons.Outlined.InstallMobile, "apk"),
        StorageBreakdownItem(stringResource(R.string.cat_archives), data.archives.totalSizeBytes, ExpressiveColors.categorySemantic("archive"), Icons.Outlined.Archive, "archive"),
        StorageBreakdownItem(stringResource(R.string.cat_downloads), data.downloads.totalSizeBytes, ExpressiveColors.categorySemantic("download"), Icons.Outlined.Download, "download"),
        StorageBreakdownItem(stringResource(R.string.cat_large_files), data.large.totalSizeBytes, ExpressiveColors.OrionAmber, Icons.AutoMirrored.Outlined.InsertDriveFile, "large"),
        StorageBreakdownItem(stringResource(R.string.cat_duplicates), data.duplicates.totalSizeBytes, ExpressiveColors.OrionRose, Icons.Outlined.FolderOpen, "duplicates")
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp)
    ) {
        // Hero Storage Bar Card
        item(key = "storage_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.container)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(28.dp))
                    .padding(20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 18.dp, y = (-14).dp)
                ) {
                    OrionSpinner(
                        polygon = OrionShapes.Cookie12Sided,
                        color = colors.accent.copy(alpha = 0.08f),
                        size = 110.dp,
                        periodMs = 28000
                    )
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.cleaner_internal_storage),
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = colors.muted
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.cleaner_free_percent, freePercent),
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "%.1f GB".format(usedGb),
                            fontFamily = LocalAppFont.current,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.cleaner_used_of_gb, "%.1f".format(totalGb)),
                            fontFamily = LocalAppFont.current,
                            fontSize = 14.sp,
                            color = colors.muted,
                            modifier = Modifier.padding(bottom = 5.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Segmented usage bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                            .clip(CircleShape)
                            .background(colors.card),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val totalUsed = usedBytes.toFloat().coerceAtLeast(1f)
                        categoryList.forEach { cat ->
                            val fraction = (cat.sizeBytes.toFloat() / totalUsed).coerceIn(0f, 1f)
                            if (fraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(fraction.coerceAtLeast(0.035f))
                                        .fillMaxHeight()
                                        .background(cat.color)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Compact 2-column legend pills
                    val legendRows = categoryList.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        legendRows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { cat ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.card)
                                            .clickable { onCategoryClick(cat.categoryKey) }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(cat.color)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = cat.name,
                                            fontFamily = LocalAppFont.current,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = formatFileSize(cat.sizeBytes),
                                            fontFamily = LocalAppFont.current,
                                            fontSize = 11.sp,
                                            color = colors.muted
                                        )
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // System Storage Manage Banner Strip
        item(key = "manage_strip") {
            OrionBannerStrip(
                title = stringResource(R.string.cleaner_gb_free, "%.1f".format(freeGb)),
                subtitle = stringResource(R.string.cleaner_open_system_manager),
                buttonLabel = stringResource(R.string.cleaner_manage),
                leadingContent = {
                    OrionTonalIcon(
                        icon = Icons.Outlined.SdCard,
                        accent = ExpressiveColors.OrionAmber,
                        size = 44.dp
                    )
                },
                onAction = onManageClick
            )
        }

        // Storage Breakdown Header
        item(key = "breakdown_header") {
            OrionSectionHeader(
                title = stringResource(R.string.cleaner_breakdown),
                subtitle = stringResource(R.string.cleaner_breakdown_sub)
            )
        }

        // 2-column Bento grid (last odd item spans full width)
        item(key = "breakdown_grid") {
            val totalUsed = usedBytes.toFloat().coerceAtLeast(1f)
            val rows = categoryList.chunked(2)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { pair ->
                    if (pair.size == 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OrionStorageCategoryCard(
                                item = pair[0],
                                totalUsed = totalUsed,
                                onClick = { onCategoryClick(pair[0].categoryKey) },
                                modifier = Modifier.weight(1f)
                            )
                            OrionStorageCategoryCard(
                                item = pair[1],
                                totalUsed = totalUsed,
                                onClick = { onCategoryClick(pair[1].categoryKey) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        OrionStorageCategoryCard(
                            item = pair[0],
                            totalUsed = totalUsed,
                            onClick = { onCategoryClick(pair[0].categoryKey) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

private data class StorageBreakdownItem(
    val name: String,
    val sizeBytes: Long,
    val color: Color,
    val icon: ImageVector,
    val categoryKey: String
)

@Composable
private fun OrionStorageCategoryCard(
    item: StorageBreakdownItem,
    totalUsed: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val pct = ((item.sizeBytes.toFloat() / totalUsed) * 100).toInt()
    val (tonalBg, tonalFg) = orionTonal(item.color)
    val cardShape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .orionSpringClick(cardShape, onClick = onClick)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), cardShape)
            .padding(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(OrionShapes.Cookie6Shape)
                        .background(tonalBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = tonalFg,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(tonalBg)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "$pct%",
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = tonalFg
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = item.name,
                fontFamily = LocalAppFont.current,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = formatFileSize(item.sizeBytes),
                fontFamily = LocalAppFont.current,
                fontSize = 12.5.sp,
                color = colors.muted
            )
        }
    }
}

@Composable
fun CategoryDetailView(
    categoryData: CleanerCategoryData,
    selectedFiles: kotlinx.collections.immutable.ImmutableSet<Int>,
    cornerRoundness: Float,
    gridColumns: Int,
    iconShape: IconShapeType,
    onFileToggle: (Int) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    if (categoryData.files.isEmpty()) {
        OrionEmptyState(
            icon = Icons.Outlined.CleaningServices,
            title = stringResource(R.string.no_files_to_clean),
            accent = colors.accent
        )
        return
    }

    val context = LocalContext.current

    LazyVerticalGrid(
        columns = GridCells.Fixed(gridColumns),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(categoryData.files, key = { it.path }) { file ->
            val isSelected = selectedFiles.contains(file.id)
            val isMedia = file.type in setOf("image", "video")
            val cardShape = RoundedCornerShape(20.dp)

            Box(
                modifier = Modifier
                    .aspectRatio(if (gridColumns > 2) 1f else 0.85f)
                    .orionSpringClick(cardShape) {
                        haptics.tap()
                        onFileToggle(file.id)
                    }
                    .background(colors.card)
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) colors.accent else colors.line.copy(alpha = colors.lineAlpha),
                        shape = cardShape
                    )
            ) {
                if (isMedia) {
                    val requestBuilder = remember(file.path) {
                        ImageRequest.Builder(context)
                            .data(File(file.path))
                            .apply { if (file.type == "video") videoFrameMillis(1000L) }
                            .build()
                    }
                    AsyncImage(
                        model = requestBuilder,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(modifier = Modifier.size(48.dp)) {
                            FileShapeIcon(
                                type = file.type,
                                name = file.name,
                                size = 48,
                                path = file.path,
                                iconShape = iconShape,
                                duration = file.duration
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = file.name,
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!file.isEmptyFolder) {
                            Text(
                                text = file.size,
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.sp,
                                color = colors.muted
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) colors.accent else colors.bg.copy(alpha = 0.65f))
                        .border(
                            width = 1.5.dp,
                            color = if (isSelected) colors.accent else Color.White.copy(alpha = 0.7f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = stringResource(R.string.common_selected),
                            tint = colors.ink,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var digitGroups = 0
    while (value >= 1024 && digitGroups < units.size - 1) {
        value /= 1024.0
        digitGroups++
    }
    return String.format(java.util.Locale.US, "%.2f %s", value, units[digitGroups])
}
