package com.filo.filemanager.ui.expressive

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.R
import com.filo.filemanager.data.share.IncomingSharePrompt
import com.filo.filemanager.ui.ExpressiveCircularLoader
import com.filo.filemanager.ui.FolderPickerDialog
import com.filo.filemanager.ui.theme.LocalAppFont
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveToFiloSheet(
    prompt: IncomingSharePrompt,
    onSave: (destinationPath: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val context = LocalContext.current

    var selectedPath by remember(prompt.selectedDestination) {
        mutableStateOf(prompt.selectedDestination)
    }
    var showFolderPicker by remember { mutableStateOf(false) }

    val files = prompt.files
    val isSingleFile = files.size == 1
    val singleFile = files.firstOrNull()

    val totalBytes = files.sumOf { it.sizeBytes }
    val totalSizeFormatted = if (totalBytes > 0) {
        android.text.format.Formatter.formatFileSize(context, totalBytes)
    } else {
        "--"
    }

    val quickDestinations = listOf(
            Triple(stringResource(R.string.cat_downloads), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath, Icons.Outlined.Download),
            Triple(stringResource(R.string.cat_documents), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).absolutePath, Icons.Outlined.Description),
            Triple(stringResource(R.string.cat_pictures), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).absolutePath, Icons.Outlined.Image),
            Triple(stringResource(R.string.cat_storage_root), Environment.getExternalStorageDirectory().absolutePath, Icons.Outlined.SdStorage)
    )

    if (showFolderPicker) {
        FolderPickerDialog(
            initialPath = selectedPath,
            onDismiss = { showFolderPicker = false },
            onFolderSelected = { folder ->
                selectedPath = folder
                showFolderPicker = false
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!prompt.isSaving) onDismiss() },
        sheetState = sheetState,
        dragHandle = null,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.container)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.muted.copy(alpha = 0.35f))
                    .align(Alignment.CenterHorizontally)
            )

            OrionSheetTitle(
                title = stringResource(R.string.save_to_filo_title),
                subtitle = if (isSingleFile) "1 incoming file ($totalSizeFormatted)" else "${files.size} incoming files ($totalSizeFormatted)",
                icon = if (isSingleFile && singleFile != null) getFileCategoryIcon(singleFile.type) else Icons.Outlined.SaveAlt,
                accent = if (isSingleFile && singleFile != null) ExpressiveColors.categorySemantic(singleFile.type) else ExpressiveColors.OrionTeal
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (isSingleFile && singleFile != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.card)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OrionTonalIcon(
                        icon = getFileCategoryIcon(singleFile.type),
                        accent = ExpressiveColors.categorySemantic(singleFile.type),
                        size = 42.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = singleFile.name,
                            fontFamily = LocalAppFont.current,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val typeLabel = singleFile.mimeType ?: singleFile.type.uppercase()
                        Text(
                            text = "${singleFile.formattedSize} · $typeLabel",
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp)
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(files) { index, file ->
                        val shape = orionSegmentedShape(index, files.size, outerRadius = 18.dp, innerRadius = 6.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(colors.card)
                                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = getFileCategoryIcon(file.type),
                                contentDescription = null,
                                tint = ExpressiveColors.categorySemantic(file.type),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = file.name,
                                fontFamily = LocalAppFont.current,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = file.formattedSize,
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.sp,
                                color = colors.muted
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            ) {
                Text(
                    text = stringResource(R.string.save_destination),
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.muted,
                    letterSpacing = 0.8.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                val isStorageRoot = selectedPath == Environment.getExternalStorageDirectory().absolutePath
                val folderDisplayName = if (isStorageRoot) "Internal Storage" else File(selectedPath).name.ifEmpty { "Internal Storage" }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .orionSpringClick(RoundedCornerShape(18.dp)) {
                            haptics.tap()
                            showFolderPicker = true
                        }
                        .background(colors.card)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OrionTonalIcon(
                        icon = Icons.Outlined.Folder,
                        accent = colors.accent,
                        size = 38.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folderDisplayName,
                            fontFamily = LocalAppFont.current,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedPath,
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.5.sp,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.save_change),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    quickDestinations.forEach { (name, path, icon) ->
                        OrionChoicePill(
                            selected = selectedPath == path,
                            label = name,
                            icon = icon,
                            onClick = {
                                haptics.tap()
                                selectedPath = path
                            }
                        )
                    }

                    OrionChoicePill(
                        selected = false,
                        label = stringResource(R.string.save_browse),
                        icon = Icons.Outlined.FolderOpen,
                        onClick = {
                            haptics.tap()
                            showFolderPicker = true
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        haptics.tap()
                        onDismiss()
                    },
                    enabled = !prompt.isSaving,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.card,
                        contentColor = colors.text
                    )
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = LocalAppFont.current
                    )
                }

                Button(
                    onClick = {
                        haptics.tap()
                        onSave(selectedPath)
                    },
                    enabled = !prompt.isSaving,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.ink
                    )
                ) {
                    if (prompt.isSaving) {
                        ExpressiveCircularLoader(
                            color = colors.ink,
                            size = 20.dp,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SaveAlt,
                            contentDescription = null,
                            tint = colors.ink,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.save_here),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = LocalAppFont.current
                        )
                    }
                }
            }
        }
    }
}

private fun getFileCategoryIcon(type: String): ImageVector {
    return when (type) {
        "image" -> Icons.Outlined.Image
        "video" -> Icons.Outlined.VideoFile
        "audio" -> Icons.Outlined.AudioFile
        "doc" -> Icons.Outlined.Description
        "apk" -> Icons.Default.Android
        "archive" -> Icons.Outlined.FolderZip
        else -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }
}
