package com.filo.filemanager.ui.expressive

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.ReceivedFilesPrompt
import com.filo.filemanager.ui.theme.LocalAppFont
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceivedFilesBottomSheet(
    prompt: ReceivedFilesPrompt,
    onOpen: (FileItem) -> Unit,
    onOpenFolder: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val context = LocalContext.current

    val files = prompt.files
    val isSingleFile = files.size == 1
    val singleFile = files.firstOrNull()
    val targetFolder = singleFile?.path?.let { File(it).parent } ?: ""

    val totalBytes = files.sumOf { it.sizeBytes }
    val totalSizeFormatted = Formatter.formatFileSize(context, totalBytes)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                title = if (isSingleFile) stringResource(R.string.transfer_file_received) else stringResource(R.string.transfer_n_files_received, files.size),
                subtitle = stringResource(R.string.transfer_from, prompt.peerAlias, totalSizeFormatted),
                icon = if (isSingleFile && singleFile != null) getFileCategoryIcon(singleFile.type) else Icons.Outlined.CheckCircle,
                accent = if (isSingleFile && singleFile != null) ExpressiveColors.categorySemantic(singleFile.type) else ExpressiveColors.OrionGreen
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (isSingleFile && singleFile != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .orionSpringClick(RoundedCornerShape(22.dp)) {
                            haptics.tap()
                            onOpen(singleFile)
                        }
                        .background(colors.card)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(22.dp))
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OrionTonalIcon(
                            icon = getFileCategoryIcon(singleFile.type),
                            accent = ExpressiveColors.categorySemantic(singleFile.type),
                            size = 44.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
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
                            Text(
                                text = stringResource(R.string.transfer_saved_to, singleFile.size),
                                fontFamily = LocalAppFont.current,
                                fontSize = 12.sp,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 190.dp)
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(files) { index, file ->
                        val shape = orionSegmentedShape(index, files.size, outerRadius = 18.dp, innerRadius = 6.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .orionSpringClick(shape) {
                                    haptics.tap()
                                    onOpen(file)
                                }
                                .background(colors.card)
                                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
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
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = file.size,
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.5.sp,
                                color = colors.muted
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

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
                        if (isSingleFile && singleFile != null) {
                            onOpen(singleFile)
                        } else {
                            onOpenFolder(targetFolder)
                        }
                    },
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.ink
                    )
                ) {
                    Icon(
                        imageVector = if (isSingleFile) Icons.Outlined.Visibility else Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSingleFile) stringResource(R.string.transfer_open_file) else stringResource(R.string.transfer_open_folder),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = LocalAppFont.current
                    )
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
