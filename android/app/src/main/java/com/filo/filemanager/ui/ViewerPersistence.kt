package com.filo.filemanager.ui

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists per-document bookmarks and last-read page/chapter across app sessions.
 */
object ViewerPersistence {
    private const val PREFS_NAME = "filo_viewer_persistence"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyFor(path: String): String =
        Integer.toHexString(path.hashCode()) + "_" + path.length

    fun getBookmarks(context: Context, path: String): Set<Int> {
        val raw = prefs(context).getString("bm_${keyFor(path)}", null) ?: return emptySet()
        return raw.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .toSet()
    }

    fun saveBookmarks(context: Context, path: String, pages: Set<Int>) {
        val editor = prefs(context).edit()
        val k = "bm_${keyFor(path)}"
        if (pages.isEmpty()) editor.remove(k)
        else editor.putString(k, pages.sorted().joinToString(","))
        editor.apply()
    }

    fun getLastPage(context: Context, path: String): Int =
        prefs(context).getInt("page_${keyFor(path)}", 0).coerceAtLeast(0)

    fun saveLastPage(context: Context, path: String, pageIndex: Int) {
        prefs(context).edit().putInt("page_${keyFor(path)}", pageIndex.coerceAtLeast(0)).apply()
    }
}
