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
