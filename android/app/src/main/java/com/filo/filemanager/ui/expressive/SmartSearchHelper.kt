package com.filo.filemanager.ui.expressive

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.FileItem
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class SmartSearchFilter(
    val minSizeBytes: Long? = null,
    val maxAgeDays: Int? = null,
    val extensionGroup: String? = null, // null, "pdf", "image", "video", "audio", "doc", "apk", "archive"
    val searchInsideText: Boolean = false
) {
    val isActive: Boolean
        get() = minSizeBytes != null || maxAgeDays != null || extensionGroup != null || searchInsideText
}

object SmartSearchHelper {

    private val textExts = setOf(
        "txt", "md", "json", "xml", "yaml", "yml", "csv", "tsv", "log",
        "kt", "java", "py", "js", "ts", "html", "htm", "css", "ini",
        "conf", "properties", "toml", "sh", "sql", "c", "cpp", "h", "rs", "go"
    )

    private val docExts = setOf("pdf", "doc", "docx", "txt", "rtf", "odt", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "csv", "md", "epub")
    private val imgExts = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg")
    private val vidExts = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "wmv", "flv")
    private val audioExts = setOf("mp3", "wav", "flac", "ogg", "m4a", "aac", "opus", "wma")
    private val apkExts = setOf("apk", "apks", "xapk", "apkm", "aab")
    private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")

    fun filterItems(items: List<FileItem>, filter: SmartSearchFilter, nowMs: Long = System.currentTimeMillis()): List<FileItem> {
        if (!filter.isActive) return items
        return items.filter { item ->
            if (item.type == "folder" && (filter.minSizeBytes != null || filter.extensionGroup != null)) {
                return@filter false
            }
            if (filter.minSizeBytes != null && item.sizeBytes < filter.minSizeBytes) {
                return@filter false
            }
            if (filter.maxAgeDays != null) {
                val cutoff = nowMs - filter.maxAgeDays.toLong() * 86_400_000L
                if (item.lastModified < cutoff) return@filter false
            }
            if (filter.extensionGroup != null) {
                val ext = item.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val match = when (filter.extensionGroup) {
                    "pdf" -> ext == "pdf"
                    "image" -> ext in imgExts
                    "video" -> ext in vidExts
                    "audio" -> ext in audioExts
                    "doc" -> ext in docExts
                    "apk" -> ext in apkExts
                    "archive" -> ext in archiveExts
                    else -> ext == filter.extensionGroup
                }
                if (!match) return@filter false
            }
            true
        }
    }

    suspend fun searchInsideTextFiles(
        folderPath: String,
        query: String,
        maxFiles: Int = 200,
        maxFileBytes: Long = 2L * 1024L * 1024L
    ): Set<String> = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.length < 2 || !folderPath.startsWith("/")) return@withContext emptySet()
        val root = File(folderPath)
        if (!root.exists() || !root.isDirectory) return@withContext emptySet()

        val matches = HashSet<String>()
        var scanned = 0
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        val regex = if (needle.startsWith("regex:", ignoreCase = true)) {
            runCatching { Regex(needle.substring(6), RegexOption.IGNORE_CASE) }.getOrNull()
        } else null

        while (stack.isNotEmpty() && scanned < maxFiles && isActive) {
            val dir = stack.removeLast()
            val children = try { dir.listFiles() } catch (_: Exception) { null } ?: continue
            for (child in children) {
                if (!isActive || scanned >= maxFiles) break
                val name = child.name
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    if (name != "Android") stack.addLast(child)
                } else if (child.isFile && child.length() in 1L..maxFileBytes) {
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext in textExts) {
                        scanned++
                        val hit = try {
                            child.useLines { lines ->
                                if (regex != null) lines.any { regex.containsMatchIn(it) }
                                else lines.any { it.contains(needle, ignoreCase = true) }
                            }
                        } catch (_: Exception) {
                            false
                        }
                        if (hit) matches.add(child.absolutePath)
                    }
                }
            }
        }
        matches
    }

    fun loadSavedFilter(context: Context): SmartSearchFilter {
        val p = context.getSharedPreferences("filo_smart_search", Context.MODE_PRIVATE)
        val minSize = p.getLong("min_size", -1L).takeIf { it > 0L }
        val maxAge = p.getInt("max_age", -1).takeIf { it > 0 }
        val ext = p.getString("ext", null)?.takeIf { it.isNotBlank() }
        return SmartSearchFilter(minSizeBytes = minSize, maxAgeDays = maxAge, extensionGroup = ext)
    }

    fun saveFilter(context: Context, filter: SmartSearchFilter) {
        context.getSharedPreferences("filo_smart_search", Context.MODE_PRIVATE).edit()
            .putLong("min_size", filter.minSizeBytes ?: -1L)
            .putInt("max_age", filter.maxAgeDays ?: -1)
            .putString("ext", filter.extensionGroup.orEmpty())
            .apply()
    }
}

@Composable
fun SmartSearchFilterRow(
    visible: Boolean,
    filter: SmartSearchFilter,
    contentSearchBusy: Boolean = false,
    onFilterChange: (SmartSearchFilter) -> Unit,
    onSavePreset: (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    AnimatedVisibility(visible = visible) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmartChip(
                label = "Today",
                selected = filter.maxAgeDays == 1,
                onClick = { onFilterChange(filter.copy(maxAgeDays = if (filter.maxAgeDays == 1) null else 1)) }
            )
            SmartChip(
                label = "7 days",
                selected = filter.maxAgeDays == 7,
                onClick = { onFilterChange(filter.copy(maxAgeDays = if (filter.maxAgeDays == 7) null else 7)) }
            )
            SmartChip(
                label = "> 10 MB",
                selected = filter.minSizeBytes == 10L * 1024L * 1024L,
                onClick = {
                    val v = 10L * 1024L * 1024L
                    onFilterChange(filter.copy(minSizeBytes = if (filter.minSizeBytes == v) null else v))
                }
            )
            SmartChip(
                label = "> 50 MB",
                selected = filter.minSizeBytes == 50L * 1024L * 1024L,
                onClick = {
                    val v = 50L * 1024L * 1024L
                    onFilterChange(filter.copy(minSizeBytes = if (filter.minSizeBytes == v) null else v))
                }
            )
            listOf("pdf" to "PDF", "doc" to "Docs", "image" to "Images", "video" to "Videos", "apk" to "APKs", "archive" to "Archives").forEach { (key, label) ->
                SmartChip(
                    label = label,
                    selected = filter.extensionGroup == key,
                    onClick = { onFilterChange(filter.copy(extensionGroup = if (filter.extensionGroup == key) null else key)) }
                )
            }
            SmartChip(
                label = if (contentSearchBusy) "Scanning text…" else "In text",
                selected = filter.searchInsideText,
                onClick = { onFilterChange(filter.copy(searchInsideText = !filter.searchInsideText)) }
            )
            if (filter.isActive && onSavePreset != null) {
                SmartChip(
                    label = "Save",
                    selected = false,
                    accent = ExpressiveColors.OrionTeal,
                    onClick = onSavePreset
                )
            }
            if (filter.isActive) {
                SmartChip(
                    label = "Clear",
                    selected = false,
                    accent = ExpressiveColors.OrionRose,
                    onClick = { onFilterChange(SmartSearchFilter()) }
                )
            }
        }
    }
}

@Composable
private fun SmartChip(
    label: String,
    selected: Boolean,
    accent: Color = ExpressiveTheme.colors.accent,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val bg = if (selected) accent.copy(alpha = 0.16f) else colors.container
    val border = if (selected) accent.copy(alpha = 0.55f) else colors.line.copy(alpha = colors.lineAlpha)
    val fg = if (selected) accent else colors.text
    Text(
        text = label,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        fontFamily = LocalAppFont.current,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}
