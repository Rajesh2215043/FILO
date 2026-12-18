package com.filo.filemanager.ui

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.ui.expressive.ExpressiveColors
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class FolderSizeEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val fileCount: Int
)

private val analyzerPalette = listOf(
    ExpressiveColors.OrionBlue,
    ExpressiveColors.OrionPurple,
    ExpressiveColors.OrionTeal,
    ExpressiveColors.OrionAmber,
    ExpressiveColors.OrionRose,
    ExpressiveColors.OrionGreen
)

@Composable
fun FolderAnalyzerScreen(
    initialRoot: String = Environment.getExternalStorageDirectory().absolutePath,
    onClose: () -> Unit,
    onOpenFolder: ((String) -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    var currentPath by remember { mutableStateOf(initialRoot) }
    var pathStack by remember { mutableStateOf(listOf(initialRoot)) }
    var entries by remember { mutableStateOf<List<FolderSizeEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableIntStateOf(0) }

    val navigateUp = {
        if (pathStack.size > 1) {
            val nextStack = pathStack.dropLast(1)
            pathStack = nextStack
            currentPath = nextStack.last()
        } else {
            onClose()
        }
    }

    BackHandler { navigateUp() }

    LaunchedEffect(currentPath, refreshTick) {
        loading = true
        entries = withContext(Dispatchers.IO) {
            analyzeDirectorySizes(File(currentPath))
        }
        loading = false
    }

    val totalBytes = remember(entries) { entries.sumOf { it.sizeBytes }.coerceAtLeast(1L) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = navigateUp) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Space Analyzer",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalAppFont.current,
                    color = colors.text
                )
                Text(
                    text = currentPath,
                    fontSize = 11.5.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { refreshTick++ }) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Rescan", tint = colors.text)
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExpressiveCircularLoader(size = 40.dp, color = colors.accent)
                    Text("Calculating folder sizes…", fontSize = 13.sp, color = colors.muted)
                }
            }
        } else {
            // Proportional Treemap Strip for Top 6 items
            if (entries.isNotEmpty()) {
                val topEntries = entries.take(6)
                val topSum = topEntries.sumOf { it.sizeBytes }.coerceAtLeast(1L)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.container)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Total in folder",
                            fontSize = 12.sp,
                            color = colors.muted
                        )
                        Text(
                            text = formatBytesReadable(entries.sumOf { it.sizeBytes }),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.text
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.card)
                    ) {
                        topEntries.forEachIndexed { idx, entry ->
                            val frac = (entry.sizeBytes.toFloat() / topSum.toFloat()).coerceAtLeast(0.03f)
                            Box(
                                modifier = Modifier
                                    .weight(frac)
                                    .fillMaxHeight()
                                    .background(analyzerPalette[idx % analyzerPalette.size])
                                    .clickable {
                                        if (entry.isDirectory) {
                                            pathStack = pathStack + entry.path
                                            currentPath = entry.path
                                        }
                                    }
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(entries, key = { _, e -> e.path }) { idx, entry ->
                    val ratio = (entry.sizeBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    val accent = analyzerPalette[idx % analyzerPalette.size]
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.container)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(16.dp))
                            .clickable {
                                if (entry.isDirectory) {
                                    pathStack = pathStack + entry.path
                                    currentPath = entry.path
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.InsertDriveFile,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (entry.isDirectory) {
                                    Text(
                                        text = "${entry.fileCount} files",
                                        fontSize = 11.sp,
                                        color = colors.muted
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = formatBytesReadable(entry.sizeBytes),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.text
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f%%", ratio * 100f),
                                    fontSize = 11.sp,
                                    color = accent
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(colors.card)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(ratio.coerceAtLeast(0.01f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(accent)
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun analyzeDirectorySizes(root: File): List<FolderSizeEntry> = withContext(Dispatchers.IO) {
    if (!root.exists() || !root.isDirectory) return@withContext emptyList()
    val children = try { root.listFiles() } catch (_: Exception) { null } ?: return@withContext emptyList()
    val out = ArrayList<FolderSizeEntry>(children.size)
    for (child in children) {
        if (!isActive) break
        if (child.isDirectory) {
            var bytes = 0L
            var count = 0
            val stack = ArrayDeque<File>()
            stack.addLast(child)
            while (stack.isNotEmpty() && isActive) {
                val d = stack.removeLast()
                val sub = try { d.listFiles() } catch (_: Exception) { null } ?: continue
                for (f in sub) {
                    if (f.isFile) {
                        bytes += f.length()
                        count++
                    } else if (f.isDirectory) {
                        stack.addLast(f)
                    }
                }
            }
            out.add(FolderSizeEntry(child.absolutePath, child.name, true, bytes, count))
        } else if (child.isFile) {
            out.add(FolderSizeEntry(child.absolutePath, child.name, false, child.length(), 1))
        }
    }
    out.sortedByDescending { it.sizeBytes }
}

private fun formatBytesReadable(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024.0 && i < units.lastIndex) {
        v /= 1024.0
        i++
    }
    return String.format(Locale.US, "%.1f %s", v, units[i])
}
