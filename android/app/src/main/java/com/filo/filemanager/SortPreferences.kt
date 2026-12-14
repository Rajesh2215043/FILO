package com.filo.filemanager

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import org.json.JSONObject
import java.util.Locale

enum class SortField(val label: String, val shortLabel: String) {
    NAME("Name", "Name"),
    DATE_MODIFIED("Date Modified", "Date"),
    SIZE("Size", "Size"),
    FILE_TYPE("File Type", "Type")
}

enum class SortDirection(val label: String, val shortLabel: String) {
    ASCENDING("Ascending", "Asc"),
    DESCENDING("Descending", "Desc")
}

enum class SortScope(val label: String) {
    THIS_FOLDER("Just for This Folder"),
    GLOBAL("For Entire File Manager")
}

enum class DocsSortBy(val label: String, val shortLabel: String) {
    DATE_DESC("Date Modified (Newest First)", "Newest"),
    DATE_ASC("Date Modified (Oldest First)", "Oldest"),
    NAME_ASC("Name (A–Z)", "Name A–Z"),
    NAME_DESC("Name (Z–A)", "Name Z–A"),
    SIZE_DESC("File Size (Largest First)", "Largest"),
    SIZE_ASC("File Size (Smallest First)", "Smallest"),
    TYPE_ASC("File Type (A–Z)", "Type A–Z"),
    TYPE_DESC("File Type (Z–A)", "Type Z–A")
}

enum class DocsGroupBy(val label: String, val shortLabel: String) {
    NONE("None (Flat List)", "Flat"),
    CATEGORY("File Type / Category", "Type"),
    DATE("Date", "Date"),
    FOLDER("Folder / Source", "Folder")
}

@Immutable
data class SortPreference(
    val field: SortField = SortField.NAME,
    val direction: SortDirection = SortDirection.ASCENDING
) {
    fun toLegacySortMode(): SortMode = when (field) {
        SortField.NAME, SortField.FILE_TYPE -> SortMode.ALPHABETICAL
        SortField.DATE_MODIFIED -> SortMode.DATE
        SortField.SIZE -> SortMode.SIZE
    }

    fun isDefault(): Boolean = field == SortField.NAME && direction == SortDirection.ASCENDING

    companion object {
        fun fromLegacySortMode(mode: SortMode): SortPreference = when (mode) {
            SortMode.ALPHABETICAL -> SortPreference(SortField.NAME, SortDirection.ASCENDING)
            SortMode.DATE -> SortPreference(SortField.DATE_MODIFIED, SortDirection.DESCENDING)
            SortMode.SIZE -> SortPreference(SortField.SIZE, SortDirection.DESCENDING)
        }
    }
}

fun normalizeSortLocationPath(location: String): String {
    val trimmed = location.trim()
    if (trimmed.isEmpty()) return "home"
    if (trimmed == "/") return "/"
    if (trimmed.endsWith(":/")) return trimmed
    return trimmed.trimEnd('/')
}

fun sortFileItems(items: List<FileItem>, pref: SortPreference): List<FileItem> {
    val locale = Locale.getDefault()
    val asc = pref.direction == SortDirection.ASCENDING

    val comparator = Comparator<FileItem> { a, b ->
        // Always group directories first
        val aIsFolder = a.type == "folder"
        val bIsFolder = b.type == "folder"
        if (aIsFolder != bIsFolder) {
            return@Comparator if (aIsFolder) -1 else 1
        }

        val primary = when (pref.field) {
            SortField.NAME -> {
                val cmp = a.name.lowercase(locale).compareTo(b.name.lowercase(locale))
                if (asc) cmp else -cmp
            }
            SortField.DATE_MODIFIED -> {
                val cmp = a.lastModified.compareTo(b.lastModified)
                if (asc) cmp else -cmp
            }
            SortField.SIZE -> {
                val cmp = a.sizeBytes.compareTo(b.sizeBytes)
                if (asc) cmp else -cmp
            }
            SortField.FILE_TYPE -> {
                if (aIsFolder && bIsFolder) {
                    val cmp = a.name.lowercase(locale).compareTo(b.name.lowercase(locale))
                    if (asc) cmp else -cmp
                } else {
                    val extA = a.name.substringAfterLast('.', "").lowercase(locale)
                    val extB = b.name.substringAfterLast('.', "").lowercase(locale)
                    val extCmp = extA.compareTo(extB)
                    if (extCmp != 0) {
                        if (asc) extCmp else -extCmp
                    } else {
                        val typeCmp = a.type.compareTo(b.type)
                        if (typeCmp != 0) {
                            if (asc) typeCmp else -typeCmp
                        } else {
                            a.name.lowercase(locale).compareTo(b.name.lowercase(locale))
                        }
                    }
                }
            }
        }
        if (primary != 0) primary else a.name.lowercase(locale).compareTo(b.name.lowercase(locale))
    }

    return items.sortedWith(comparator)
}

class SortPreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("sift_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_GLOBAL_FIELD = "global_sort_field"
        private const val KEY_GLOBAL_DIR = "global_sort_direction"
        private const val KEY_FOLDER_OVERRIDES = "folder_sort_overrides"
    }

    fun getGlobalSort(): SortPreference {
        val fieldName = prefs.getString(KEY_GLOBAL_FIELD, SortField.NAME.name)
        val dirName = prefs.getString(KEY_GLOBAL_DIR, SortDirection.ASCENDING.name)
        val field = runCatching { SortField.valueOf(fieldName ?: SortField.NAME.name) }
            .getOrDefault(SortField.NAME)
        val dir = runCatching { SortDirection.valueOf(dirName ?: SortDirection.ASCENDING.name) }
            .getOrDefault(SortDirection.ASCENDING)
        return SortPreference(field, dir)
    }

    fun setGlobalSort(pref: SortPreference) {
        prefs.edit()
            .putString(KEY_GLOBAL_FIELD, pref.field.name)
            .putString(KEY_GLOBAL_DIR, pref.direction.name)
            .apply()
    }

    private fun readOverridesMap(): MutableMap<String, SortPreference> {
        val raw = prefs.getString(KEY_FOLDER_OVERRIDES, null) ?: return mutableMapOf()
        val result = mutableMapOf<String, SortPreference>()
        try {
            val json = JSONObject(raw)
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = json.optJSONObject(k) ?: continue
                val field = runCatching { SortField.valueOf(obj.optString("field")) }.getOrNull() ?: continue
                val dir = runCatching { SortDirection.valueOf(obj.optString("direction")) }.getOrNull() ?: continue
                result[k] = SortPreference(field, dir)
            }
        } catch (_: Exception) {}
        return result
    }

    private fun writeOverridesMap(map: Map<String, SortPreference>) {
        val json = JSONObject()
        for ((k, v) in map) {
            json.put(k, JSONObject().apply {
                put("field", v.field.name)
                put("direction", v.direction.name)
            })
        }
        prefs.edit().putString(KEY_FOLDER_OVERRIDES, json.toString()).apply()
    }

    fun getFolderOverride(location: String): SortPreference? {
        val key = normalizeSortLocationPath(location)
        return readOverridesMap()[key]
    }

    fun setFolderOverride(location: String, pref: SortPreference) {
        val key = normalizeSortLocationPath(location)
        val map = readOverridesMap()
        map[key] = pref
        writeOverridesMap(map)
    }

    fun clearFolderOverride(location: String) {
        val key = normalizeSortLocationPath(location)
        val map = readOverridesMap()
        if (map.remove(key) != null) {
            writeOverridesMap(map)
        }
    }

    /**
     * Returns Pair(effectiveSortPreference, isCustomFolderOverride).
     */
    fun getEffectiveSort(location: String): Pair<SortPreference, Boolean> {
        val override = getFolderOverride(location)
        return if (override != null) {
            override to true
        } else {
            getGlobalSort() to false
        }
    }
}

fun classifyDocumentCategory(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.getDefault())
    return when (ext) {
        "pdf" -> "PDF"
        "doc", "docx", "rtf", "odt" -> "Word"
        "xls", "xlsx", "xlsm", "ods", "csv", "tsv" -> "Excel & CSV"
        "ppt", "pptx", "pptm", "pps", "ppsx", "odp" -> "PowerPoint"
        else -> "Text & Others"
    }
}

fun canonicalCategoryKey(categoryKey: String): String {
    return when (categoryKey.trim().lowercase(Locale.getDefault())) {
        "image", "images" -> "images"
        "video", "videos" -> "videos"
        "audio", "music" -> "audio"
        "doc", "docs", "documents" -> "docs"
        "apk", "app", "apps" -> "apks"
        "archive", "archives" -> "archives"
        "download", "downloads" -> "downloads"
        "large", "largefiles", "other files", "other" -> "large"
        "duplicate", "duplicates" -> "duplicates"
        "empty folders", "empty_folders" -> "empty_folders"
        else -> categoryKey.trim().lowercase(Locale.getDefault())
    }
}

fun classifyItemByCategoryAndType(categoryKey: String, fileName: String): String {
    val canonical = canonicalCategoryKey(categoryKey)
    if (canonical == "docs") return classifyDocumentCategory(fileName)

    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.getDefault())
    if (canonical in setOf("downloads", "large", "duplicates")) {
        return when (ext) {
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg" -> "Images"
            "mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "m4v", "wmv", "flv" -> "Videos"
            "mp3", "flac", "wav", "m4a", "ogg", "aac", "opus", "wma", "amr" -> "Audio"
            "pdf", "doc", "docx", "txt", "json", "md", "csv", "tsv", "rtf", "odt",
            "xls", "xlsx", "xlsm", "ods", "ppt", "pptx", "pptm", "pps", "ppsx", "odp" -> "Documents"
            "apk", "xapk", "apks", "apkm" -> "APKs"
            "zip", "rar", "7z", "tar", "gz", "bz2", "xz" -> "Archives"
            else -> if (ext.isNotEmpty()) "${ext.uppercase(Locale.getDefault())} Files" else "Other"
        }
    }
    return when (ext) {
        "" -> "Other"
        "jpeg" -> "JPG"
        else -> ext.uppercase(Locale.getDefault())
    }
}

fun sortDocumentItems(items: List<FileItem>, sortBy: DocsSortBy): List<FileItem> {
    if (items.size <= 1) return items
    val locale = Locale.getDefault()
    val comparator = Comparator<FileItem> { a, b ->
        val primary = when (sortBy) {
            DocsSortBy.DATE_DESC -> b.lastModified.compareTo(a.lastModified)
            DocsSortBy.DATE_ASC -> a.lastModified.compareTo(b.lastModified)
            DocsSortBy.NAME_ASC -> a.name.lowercase(locale).compareTo(b.name.lowercase(locale))
            DocsSortBy.NAME_DESC -> b.name.lowercase(locale).compareTo(a.name.lowercase(locale))
            DocsSortBy.SIZE_DESC -> b.sizeBytes.compareTo(a.sizeBytes)
            DocsSortBy.SIZE_ASC -> a.sizeBytes.compareTo(b.sizeBytes)
            DocsSortBy.TYPE_ASC -> {
                val extA = a.name.substringAfterLast('.', "").lowercase(locale)
                val extB = b.name.substringAfterLast('.', "").lowercase(locale)
                extA.compareTo(extB)
            }
            DocsSortBy.TYPE_DESC -> {
                val extA = a.name.substringAfterLast('.', "").lowercase(locale)
                val extB = b.name.substringAfterLast('.', "").lowercase(locale)
                extB.compareTo(extA)
            }
        }
        if (primary != 0) primary else a.name.lowercase(locale).compareTo(b.name.lowercase(locale))
    }
    return items.sortedWith(comparator)
}

private val docsMonthYearFormat = object : ThreadLocal<java.text.SimpleDateFormat>() {
    override fun initialValue(): java.text.SimpleDateFormat =
        java.text.SimpleDateFormat("MMMM yyyy", Locale.getDefault())
}

private val categoryDayFormat = object : ThreadLocal<java.text.SimpleDateFormat>() {
    override fun initialValue(): java.text.SimpleDateFormat =
        java.text.SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
}

fun groupDocumentItems(
    items: List<FileItem>,
    groupBy: DocsGroupBy,
    sortBy: DocsSortBy,
    nowMs: Long = System.currentTimeMillis()
): LinkedHashMap<String, List<FileItem>> {
    return groupCategoryItems(
        items = items,
        categoryKey = "docs",
        groupBy = groupBy,
        sortBy = sortBy,
        dayGranularityForDate = false,
        nowMs = nowMs
    )
}

fun groupCategoryItems(
    items: List<FileItem>,
    categoryKey: String,
    groupBy: DocsGroupBy,
    sortBy: DocsSortBy,
    dayGranularityForDate: Boolean = canonicalCategoryKey(categoryKey) != "docs",
    nowMs: Long = System.currentTimeMillis()
): LinkedHashMap<String, List<FileItem>> {
    val result = linkedMapOf<String, List<FileItem>>()
    if (items.isEmpty()) return result

    when (groupBy) {
        DocsGroupBy.NONE -> {
            result[""] = sortDocumentItems(items, sortBy)
        }
        DocsGroupBy.CATEGORY -> {
            val canonical = canonicalCategoryKey(categoryKey)
            if (canonical == "docs") {
                val buckets = linkedMapOf<String, MutableList<FileItem>>(
                    "PDF" to mutableListOf(),
                    "Word" to mutableListOf(),
                    "Excel & CSV" to mutableListOf(),
                    "PowerPoint" to mutableListOf(),
                    "Text & Others" to mutableListOf()
                )
                for (item in items) {
                    buckets[classifyDocumentCategory(item.name)]?.add(item)
                }
                for ((label, list) in buckets) {
                    if (list.isNotEmpty()) {
                        result[label] = sortDocumentItems(list, sortBy)
                    }
                }
            } else {
                val locale = Locale.getDefault()
                val buckets = linkedMapOf<String, MutableList<FileItem>>()
                for (item in items) {
                    val label = classifyItemByCategoryAndType(canonical, item.name)
                    buckets.getOrPut(label) { mutableListOf() }.add(item)
                }
                val ordered = if (sortBy == DocsSortBy.TYPE_DESC) {
                    buckets.entries.sortedByDescending { it.key.lowercase(locale) }
                } else if (sortBy == DocsSortBy.TYPE_ASC) {
                    buckets.entries.sortedBy { it.key.lowercase(locale) }
                } else {
                    buckets.entries.sortedWith(
                        compareByDescending<Map.Entry<String, MutableList<FileItem>>> { it.value.size }
                            .thenBy { it.key.lowercase(locale) }
                    )
                }
                for ((label, list) in ordered) {
                    result[label] = sortDocumentItems(list, sortBy)
                }
            }
        }
        DocsGroupBy.DATE -> {
            val cal = java.util.Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            val todayStart = cal.timeInMillis
            val yesterdayStart = todayStart - 86_400_000L
            val weekStart = todayStart - 6L * 86_400_000L
            cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
            val monthStart = cal.timeInMillis
            val monthFmt = docsMonthYearFormat.get()!!
            val dayFmt = categoryDayFormat.get()!!

            val timeOrdered = if (sortBy == DocsSortBy.DATE_ASC) {
                items.sortedBy { it.lastModified }
            } else {
                items.sortedByDescending { it.lastModified }
            }

            val buckets = linkedMapOf<String, MutableList<FileItem>>()
            var lastDayKey = Long.MIN_VALUE
            var lastDayLabel = ""
            for (item in timeOrdered) {
                val ts = item.lastModified
                val label = if (dayGranularityForDate) {
                    when {
                        ts <= 0L -> "Earlier"
                        ts >= todayStart -> "Today"
                        ts >= yesterdayStart -> "Yesterday"
                        else -> {
                            val dayBucket = ts / 86_400_000L
                            if (dayBucket == lastDayKey) {
                                lastDayLabel
                            } else {
                                lastDayKey = dayBucket
                                lastDayLabel = dayFmt.format(java.util.Date(ts))
                                lastDayLabel
                            }
                        }
                    }
                } else {
                    when {
                        ts <= 0L -> "Earlier"
                        ts >= todayStart -> "Today"
                        ts >= yesterdayStart -> "Yesterday"
                        ts >= weekStart -> "This Week"
                        ts >= monthStart -> "Earlier This Month"
                        else -> monthFmt.format(java.util.Date(ts))
                    }
                }
                buckets.getOrPut(label) { mutableListOf() }.add(item)
            }
            for ((label, list) in buckets) {
                result[label] = sortDocumentItems(list, sortBy)
            }
        }
        DocsGroupBy.FOLDER -> {
            val locale = Locale.getDefault()
            val buckets = linkedMapOf<String, MutableList<FileItem>>()
            for (item in items) {
                val p = item.path
                val folderName = when {
                    p.startsWith("drive_id:") -> "Google Drive"
                    p.contains('/') -> p.substringBeforeLast('/').substringAfterLast('/').ifBlank { "Storage" }
                    else -> "Storage"
                }
                buckets.getOrPut(folderName) { mutableListOf() }.add(item)
            }
            val orderedEntries = buckets.entries.sortedWith(
                compareByDescending<Map.Entry<String, MutableList<FileItem>>> { it.value.size }
                    .thenBy { it.key.lowercase(locale) }
            )
            for ((label, list) in orderedEntries) {
                result[label] = sortDocumentItems(list, sortBy)
            }
        }
    }
    return result
}
