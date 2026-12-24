package com.filo.filemanager.ui.expressive

import com.filo.filemanager.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.filo.filemanager.FileItem
import com.filo.filemanager.ui.getFolderAccent
import java.io.File
import java.util.Locale

private val thumbImageExts = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
private val thumbVideoExts = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "m4v")
private val thumbAudioExts = setOf("mp3", "flac", "wav", "m4a", "ogg", "aac", "opus", "wma")
private val thumbDocExts = setOf("doc", "docx", "txt", "rtf", "odt")
private val thumbAllDocExts = setOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "xlsm", "ods", "ppt", "pptx", "pptm", "pps", "ppsx", "odp", "csv", "tsv", "rtf", "odt", "md", "xml", "html", "htm")
private val thumbSpreadsheetExts = setOf("xls", "xlsx", "xlsm", "ods", "csv", "tsv")
private val thumbSlideExts = setOf("ppt", "pptx", "pptm", "pps", "ppsx", "odp")
private val thumbApkExts = setOf("apk", "xapk", "apks")
private val thumbArchiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
private val thumbPreviewExts = setOf(
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif",
    "mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "m4v",
    "pdf", "docx", "pptx", "pptm", "ppt", "ppsx", "pps", "odp", "xlsx", "xlsm", "apk"
)
private val thumbTypes = setOf("image", "video", "doc")

fun hasThumbnail(file: FileItem): Boolean {
    if (file.type == "folder") return false
    val ext = file.name.substringAfterLast('.', "").lowercase(Locale.getDefault())
    return file.thumbnailLink != null || (
        file.path.isNotEmpty() && (
            file.type in thumbTypes || ext in thumbPreviewExts
        )
    )
}

fun fileCategoryForName(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
    return when (ext) {
        in thumbImageExts -> "images"
        in thumbVideoExts -> "videos"
        in thumbAudioExts -> "audio"
        in thumbAllDocExts -> "docs"
        in thumbApkExts -> "apps"
        in thumbArchiveExts -> "archives"
        else -> "large"
    }
}

fun fileIconForFile(type: String, ext: String): ImageVector {
    return when {
        type == "folder" -> Icons.Outlined.Folder
        type == "image" || ext in thumbImageExts -> Icons.Outlined.Image
        type == "video" || ext in thumbVideoExts -> Icons.Outlined.VideoFile
        type == "audio" || ext in thumbAudioExts -> Icons.Outlined.AudioFile
        ext == "pdf" -> Icons.Outlined.PictureAsPdf
        ext in thumbDocExts -> Icons.Outlined.Description
        ext in thumbSpreadsheetExts -> Icons.Outlined.TableChart
        ext in thumbSlideExts -> Icons.Outlined.Slideshow
        ext in thumbApkExts -> Icons.Outlined.Android
        ext in thumbArchiveExts -> Icons.Outlined.Archive
        else -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }
}

@Composable
fun ExpressiveFileThumbnail(
    file: FileItem,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    shape: Shape? = null,
    lobes: Int = cookieLobesForName(file.name),
    iconShapeType: com.filo.filemanager.IconShapeType = LocalIconShapeType.current,
    context: android.content.Context = LocalContext.current
) {
    val activeShape = shape ?: rememberIconShape(type = iconShapeType, lobes = lobes)
    val colors = ExpressiveTheme.colors
    val ext = remember(file.name) { file.name.substringAfterLast('.', "").lowercase(Locale.getDefault()) }
    val pastel = remember(file.name, file.type) {
        if (file.type == "folder") getFolderAccent(file.name)
        else ExpressiveTokens.categoryPastel(fileCategoryForName(file.name))
    }
    val fallbackIcon = remember(file.type, ext) { fileIconForFile(file.type, ext) }

    if (isSelected) {
        Box(
            modifier = modifier
                .size(size)
                .clip(activeShape)
                .background(colors.accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = stringResource(R.string.common_selected),
                tint = colors.ink,
                modifier = Modifier.size(size * 0.48f)
            )
        }
    } else if (hasThumbnail(file)) {
        var loadFailed by remember(file.path, file.thumbnailLink) { mutableStateOf(false) }
        Box(
            modifier = modifier
                .size(size)
                .clip(activeShape)
                .background(pastel.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            if (!loadFailed) {
                val isVideo = remember(file.type, ext) { file.type == "video" || ext in thumbVideoExts }
                val model = remember(file.path, file.thumbnailLink) {
                    when {
                        file.thumbnailLink != null -> file.thumbnailLink
                        file.path.isNotEmpty() -> File(file.path)
                        else -> null
                    }
                }
                if (model != null) {
                    val targetPx = if (size.value >= 64f) 320 else 160
                    val request = remember(model, targetPx, isVideo) {
                        ImageRequest.Builder(context)
                            .data(model)
                            .size(targetPx)
                            .allowRgb565(true)
                            .crossfade(false)
                            .apply {
                                if (isVideo) {
                                    videoFrameMillis(1000L)
                                }
                            }
                            .listener(
                                onError = { _, _ -> loadFailed = true }
                            )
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
                                .size(size * 0.44f)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(size * 0.28f)
                            )
                        }
                    }
                } else {
                    Icon(
                        imageVector = fallbackIcon,
                        contentDescription = null,
                        tint = ExpressiveTokens.OnPastel,
                        modifier = Modifier.size(size * 0.48f)
                    )
                }
            } else {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = ExpressiveTokens.OnPastel,
                    modifier = Modifier.size(size * 0.48f)
                )
            }
        }
    } else {
        CookieIcon(
            icon = fallbackIcon,
            bgColor = pastel,
            iconTint = ExpressiveTokens.OnPastel,
            size = size,
            shape = activeShape
        )
    }
}
