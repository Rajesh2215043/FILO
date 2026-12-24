package com.filo.filemanager.ui

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.filo.filemanager.FileItem
import com.filo.filemanager.FileRepository
import com.filo.filemanager.R
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FolderPickerDialog(
    initialPath: String = Environment.getExternalStorageDirectory().path,
    onDismiss: () -> Unit,
    onFolderSelected: (String) -> Unit,
    cornerRoundness: Float = 0.5f,
    confirmLabel: String? = null
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var currentPath by remember { mutableStateOf(initialPath) }
    var folders by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    val coroutineScope = rememberCoroutineScope()
    val repository = remember { FileRepository(context) }

    fun loadFolders(path: String) {
        isLoading = true
        coroutineScope.launch {
            val files = repository.getFiles(path)
            folders = files.filter { it.type == "folder" }.sortedBy { it.name.lowercase() }
            currentPath = path
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadFolders(currentPath)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxHeight(0.8f)
            .fillMaxWidth(0.92f),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = colors.container,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (currentPath != Environment.getExternalStorageDirectory().path) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .orionSpringClick(CircleShape) {
                                val parent = File(currentPath).parent
                                if (parent != null) loadFolders(parent)
                            }
                            .background(colors.card)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = colors.text,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    OrionTonalIcon(
                        icon = Icons.Outlined.FolderOpen,
                        accent = colors.accent,
                        size = 36.dp
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.common_select_location),
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    Text(
                        text = currentPath,
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxSize()) {
                when {
                    isLoading -> {
                        OrionListSkeleton(rows = 5)
                    }
                    folders.isEmpty() -> {
                        OrionEmptyState(
                            icon = Icons.Outlined.FolderOpen,
                            title = stringResource(R.string.no_folders_here),
                            accent = colors.accent
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            itemsIndexed(
                                items = folders,
                                key = { _, folder -> folder.path }
                            ) { index, folder ->
                                val shape = orionSegmentedShape(index, folders.size, outerRadius = 18.dp, innerRadius = 6.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .orionSpringClick(shape) { loadFolders(folder.path) }
                                        .background(colors.card)
                                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OrionTonalIcon(
                                        icon = Icons.Default.Folder,
                                        accent = ExpressiveColors.OrionAmber,
                                        size = 34.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = folder.name,
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.text,
                                        maxLines = 1,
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
                onClick = { onFolderSelected(currentPath) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
            ) {
                Text(
                    text = confirmLabel ?: stringResource(R.string.extract_action),
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = CircleShape) {
                Text(
                    text = stringResource(R.string.cancel),
                    fontFamily = LocalAppFont.current,
                    color = colors.muted
                )
            }
        }
    )
}
