package com.filo.filemanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.ArchiveService
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import java.io.File

@Composable
fun ArchiveViewerDialog(
    archiveFile: FileItem,
    onDismiss: () -> Unit,
    onExtractRequest: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    var fileList by remember { mutableStateOf<List<String>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(archiveFile) {
        isLoading = true
        errorMessage = null
        try {
            val list = ArchiveService.listContents(File(archiveFile.path))
            fileList = list
        } catch (e: Exception) {
            errorMessage = e.message ?: "Failed to read archive"
        } finally {
            isLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.container,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = Icons.Outlined.FolderZip,
                    accent = ExpressiveColors.OrionPurple,
                    size = 40.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = archiveFile.name,
                        fontFamily = LocalAppFont.current,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isLoading && errorMessage == null) {
                        Text(
                            text = "${fileList.size} entries",
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            color = colors.muted
                        )
                    }
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            ExpressiveCircularLoader(size = 32.dp, strokeWidth = 3.dp, color = colors.accent)
                        }
                    }
                    errorMessage != null -> {
                        Text(
                            text = errorMessage!!,
                            fontFamily = LocalAppFont.current,
                            color = ExpressiveColors.OrionRose
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            itemsIndexed(fileList) { index, fileName ->
                                val shape = orionSegmentedShape(index, fileList.size, outerRadius = 16.dp, innerRadius = 5.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .background(colors.card)
                                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.5f), shape)
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                                        contentDescription = null,
                                        tint = colors.muted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = fileName,
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 13.sp,
                                        color = colors.text,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { haptics.tap(); onExtractRequest() },
                enabled = !isLoading && errorMessage == null,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
            ) {
                Text(stringResource(R.string.extract_archive), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = { haptics.tap(); onDismiss() }, shape = CircleShape) {
                Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
            }
        }
    )
}
