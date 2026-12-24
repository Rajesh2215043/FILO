package com.filo.filemanager

import androidx.compose.runtime.Immutable

import android.content.Context
import android.os.Environment
import android.provider.DocumentsContract
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.yield
import java.io.File
import java.io.InputStream
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.accounts.Account
import com.filo.filemanager.data.appLanguageResourceContext
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import org.json.JSONArray
import org.json.JSONObject

enum class SortMode { ALPHABETICAL, DATE, SIZE }

@Immutable
data class FileItem(
    val id: Int,
    val path: String,
    val name: String,
    val type: String,
    val kind: String,
    val size: String,
    val changed: String,
    val owner: String,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val isEmptyFolder: Boolean = false,
    val sizeBytes: Long = 0,
    val lastModified: Long = 0,
    val originalPath: String? = null,
    val encodedTrashName: String? = null,
    val encodedVaultName: String? = null,
    val duration: String? = null,
    val thumbnailLink: String? = null,
    val folderItemCount: Int? = null
) {
    val isHidden: Boolean get() = name.startsWith(".")
}

@Immutable
data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val splitApkPaths: List<String>,
    val apkSizeBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val isSystemApp: Boolean,
    val isLaunchable: Boolean
)

internal fun sanitizeBackupFileName(appName: String, versionName: String, ext: String): String {
    val safeName = appName.replace(Regex("[^\\p{L}\\p{M}\\p{N}._ -]"), "_").trim().ifEmpty { "app" }
    val safeVer = versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim().ifEmpty { "1.0" }
    return "${safeName}_v${safeVer}.$ext"
}

fun suggestNonConflictingName(originalName: String, existingNames: Set<String>): String {
    val isHidden = originalName.startsWith(".")
    val rawName = if (isHidden) originalName.removePrefix(".") else originalName
    val dotIndex = rawName.lastIndexOf('.')
    val base = if (dotIndex > 0) rawName.substring(0, dotIndex) else rawName
    val ext = if (dotIndex > 0) rawName.substring(dotIndex) else ""
    val prefix = if (isHidden) "." else ""
    var counter = 1
    var candidate: String
    do {
        candidate = "$prefix$base ($counter)$ext"
        counter++
    } while (existingNames.contains(candidate))
    return candidate
}

data class FileDetails(
    val name: String,
    val path: String,
    val isFolder: Boolean,
    val size: String,
    val changed: String,
    val owner: String,
    val itemCount: Int? = null,
    val resolution: String? = null,
    val duration: String? = null,
    val format: String? = null
)

@Immutable
data class HomeShortcut(
    val path: String,
    val name: String,
    val kind: String,
    val isFolder: Boolean,
    val isRemote: Boolean = false,
    val subtitle: String = "",
    val pinnedAt: Long = 0L
)

fun isRemoteLocationPath(path: String): Boolean {
    return path == "drive" || path.startsWith("drive_id:") ||
        path == "mega" || path.startsWith("mega_id:") ||
        path == "dropbox" || path.startsWith("dropbox_id:") ||
        path.startsWith("smb_") ||
        path.startsWith("ftp_") ||
        path.startsWith("sftp_") ||
        path.startsWith("webdav_") ||
        path.startsWith("nextcloud_")
}

fun buildHomeShortcut(
    file: FileItem,
    subtitle: String = ""
): HomeShortcut {
    val isFolder = file.type == "folder" || file.kind == "folder"
    val isRemote = isRemoteLocationPath(file.path)
    val resolvedKind = when {
        isRemote && isFolder -> "remote"
        isFolder -> "folder"
        else -> file.type.ifBlank { "file" }
    }
    val resolvedSubtitle = subtitle.ifBlank {
        when {
            file.path.startsWith("drive") -> "Google Drive"
            file.path.startsWith("mega") -> "MEGA"
            file.path.startsWith("dropbox") -> "Dropbox"
            file.path.startsWith("smb_") -> "SMB Share"
            file.path.startsWith("ftp_") -> "FTP Server"
            file.path.startsWith("sftp_") -> "SFTP Server"
            file.path.startsWith("nextcloud_") -> "Nextcloud"
            file.path.startsWith("webdav_") -> "WebDAV"
            file.path.startsWith("/") -> File(file.path).parentFile?.name?.ifBlank { "Storage" } ?: "Storage"
            else -> "Shortcut"
        }
    }
    return HomeShortcut(
        path = file.path,
        name = file.name.ifBlank { file.path.substringAfterLast('/').ifBlank { "Shortcut" } },
        kind = resolvedKind,
        isFolder = isFolder,
        isRemote = isRemote,
        subtitle = resolvedSubtitle,
        pinnedAt = System.currentTimeMillis()
    )
}

class FileRepository(private val context: Context) {
    private val videoDurationCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private suspend fun listRestrictedFiles(location: String, dateFormat: java.text.SimpleDateFormat): List<FileItem>? {
        if (!location.contains("Android/data") && !location.contains("Android/obb") && !hasShizuku()) return null
        
        val items = mutableListOf<FileItem>()
        var idCounter = 10000

        // 1. Try Shizuku via direct newProcess (avoids binder timeouts and Shevery IPC crashes)
        if (hasShizuku()) {
            try {
                val m = rikka.shizuku.Shizuku::class.java.getDeclaredMethods().find { it.name == "newProcess" }
                m?.isAccessible = true
                val process = m?.invoke(null, arrayOf("sh", "-c", "ls -1Ap \"$location\" 2>/dev/null"), null, null) as? Process
                if (process == null) return emptyList()
                val reader = java.io.BufferedReader(java.io.InputStreamReader(process.inputStream))
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val p = line ?: continue
                    if (p.isEmpty()) continue
                    val isDir = p.endsWith("/")
                    val name = if (isDir) p.dropLast(1) else p
                    if (name == "." || name == "..") continue
                    
                    val fileTypeStr = if (isDir) "directory" else "file"
                    val sizeBytes = 0L
                    val lastModSec = 0L
                                
                    val type = when {
                        isDir -> "folder"
                        else -> {
                            val ext = name.substringAfterLast(".", "").lowercase(java.util.Locale.getDefault())
                            when (ext) {
                                "jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg" -> "image"
                                "mp4", "mkv", "avi", "mov", "webm" -> "video"
                                "mp3", "wav", "ogg", "flac", "m4a" -> "audio"
                                "zip", "rar", "7z", "tar", "gz" -> "archive"
                                "pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ppt", "pptx", "pptm", "pps", "ppsx", "xml", "html", "htm", "md", "csv", "tsv", "log", "yaml", "yml", "rtf", "odt", "ods", "odp", "epub", "ini", "conf", "properties", "toml" -> "doc"
                                "apk" -> "apk"
                                else -> "file"
                            }
                        }
                    }
                    val kind = when (type) {
                        "folder" -> "folder"
                        "image", "video", "audio" -> "media"
                        "archive" -> "archive"
                        "doc" -> "doc"
                        else -> "file"
                    }
                    val sizeStr = if (isDir) "" else formatSize(sizeBytes)
                    val changedStr = ""
                    val filePath = if (location.endsWith("/")) location + name else "$location/$name"
                    
                    items.add(FileItem(
                        id = idCounter++,
                        path = filePath,
                        name = name,
                        type = type,
                        kind = kind,
                        size = sizeStr,
                        changed = changedStr,
                        owner = "Me",
                        isPinned = false,
                        isEmptyFolder = (isDir && sizeBytes == 0L),
                        sizeBytes = if (isDir) 0 else sizeBytes,
                        lastModified = lastModSec * 1000,
                        duration = null
                    ))
                }
                process.waitFor()
                if (items.isNotEmpty()) return items
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return emptyList()
    }

    private fun listMediaStoreFiles(
        folderPath: String,
        dateFormat: java.text.SimpleDateFormat
    ): List<FileItem>? {
        try {
            val normalizedPath = if (folderPath.endsWith("/")) folderPath else "$folderPath/"
            val uri = android.provider.MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                android.provider.MediaStore.MediaColumns.DATA,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.SIZE,
                android.provider.MediaStore.MediaColumns.DATE_MODIFIED
            )
            val selection = "${android.provider.MediaStore.MediaColumns.DATA} LIKE ?"
            val selectionArgs = arrayOf("$normalizedPath%")
            val cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
            cursor?.use { c ->
                val dataIdx = c.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                val nameIdx = c.getColumnIndex(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(android.provider.MediaStore.MediaColumns.SIZE)
                val dateIdx = c.getColumnIndex(android.provider.MediaStore.MediaColumns.DATE_MODIFIED)

                val directChildren = mutableMapOf<String, FileItem>()
                var idCounter = 30000

                while (c.moveToNext()) {
                    val fullPath = if (dataIdx != -1) c.getString(dataIdx) else null ?: continue
                    if (!fullPath.startsWith(normalizedPath)) continue
                    val relPath = fullPath.substring(normalizedPath.length)
                    if (relPath.isEmpty()) continue

                    val isDir = relPath.contains("/")
                    val childName = if (isDir) relPath.substringBefore("/") else (if (nameIdx != -1) c.getString(nameIdx) ?: relPath else relPath)
                    val childPath = normalizedPath + childName

                    if (directChildren.containsKey(childName)) {
                        continue
                    }

                    val sizeBytes = if (isDir) 0L else (if (sizeIdx != -1) c.getLong(sizeIdx) else 0L)
                    val lastModSec = if (dateIdx != -1) c.getLong(dateIdx) else 0L

                    val type = when {
                        isDir -> "folder"
                        else -> {
                            val ext = childName.substringAfterLast(".", "").lowercase(Locale.getDefault())
                            when (ext) {
                                "jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg" -> "image"
                                "mp4", "mkv", "avi", "mov", "webm" -> "video"
                                "mp3", "wav", "ogg", "flac", "m4a" -> "audio"
                                "zip", "rar", "7z", "tar", "gz" -> "archive"
                                "pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ppt", "pptx", "pptm", "pps", "ppsx", "xml", "html", "htm", "md", "csv", "tsv", "log", "yaml", "yml", "rtf", "odt", "ods", "odp", "epub", "ini", "conf", "properties", "toml" -> "doc"
                                "apk" -> "apk"
                                else -> "file"
                            }
                        }
                    }
                    val kind = when (type) {
                        "folder" -> "folder"
                        "image", "video", "audio" -> "media"
                        "archive" -> "archive"
                        "doc" -> "doc"
                        else -> "file"
                    }
                    val sizeStr = if (isDir) "" else formatSize(sizeBytes)
                    val changedStr = if (lastModSec > 0) dateFormat.format(Date(lastModSec * 1000)) else ""

                    directChildren[childName] = FileItem(
                        id = idCounter++,
                        path = childPath,
                        name = childName,
                        type = type,
                        kind = kind,
                        size = sizeStr,
                        changed = changedStr,
                        owner = "Me",
                        isPinned = false,
                        isEmptyFolder = false,
                        sizeBytes = sizeBytes,
                        lastModified = lastModSec * 1000
                    )
                }

                if (directChildren.isNotEmpty()) {
                    return directChildren.values.sortedWith(
                        compareBy({ !it.type.equals("folder") }, { it.name.lowercase() })
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    private fun runShizukuCommand(cmd: String): Boolean {
        return try {
            val m = rikka.shizuku.Shizuku::class.java.getDeclaredMethods().find { it.name == "newProcess" }
            m?.isAccessible = true
            val process = m?.invoke(null, arrayOf("sh", "-c", cmd), null, null) as? Process
            process?.waitFor() == 0
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
    
    suspend fun deleteRestrictedPath(path: String): Boolean {
        if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(path)) {
            return com.filo.filemanager.data.SafStorageHelper.delete(context, path)
        }
        if (path.contains("Android/data") || path.contains("Android/obb")) {
            if (hasShizuku()) {
                return runShizukuCommand("rm -rf \"$path\"")
            }
        }
        val file = java.io.File(path)
        var deleted = file.deleteRecursively()
        if (!deleted && file.exists()) {
            try {
                val uri = android.provider.MediaStore.Files.getContentUri("external")
                context.contentResolver.delete(uri, "${android.provider.MediaStore.MediaColumns.DATA} = ?", arrayOf(path))
            } catch (e: Exception) {}
            if (hasShizuku()) {
                deleted = runShizukuCommand("rm -rf \"$path\"")
            }
        }
        try {
            android.media.MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
        } catch (e: Exception) {}
        return deleted || !file.exists()
    }

        fun runShizukuCommandWithOutput(cmd: String): Pair<Boolean, String> {
        return try {
            val m = rikka.shizuku.Shizuku::class.java.getDeclaredMethods().find { it.name == "newProcess" }
            m?.isAccessible = true
            val process = m?.invoke(null, arrayOf("sh", "-c", cmd), null, null) as? Process
            
            if (process == null) return Pair(false, "Process is null")
            
            val reader = java.io.BufferedReader(java.io.InputStreamReader(process.inputStream))
            val errReader = java.io.BufferedReader(java.io.InputStreamReader(process.errorStream))
            
            var output = ""
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                output += line + "\\n"
            }
            while (errReader.readLine().also { line = it } != null) {
                output += line + "\\n"
            }
            
            val exitCode = process.waitFor()
            Pair(exitCode == 0, output)
        } catch (e: Exception) {
            Pair(false, e.message ?: "Unknown error")
        }
    }
    
            fun uninstallApkSilent(packageName: String): Pair<Boolean, String> {
        if (!hasShizuku()) return Pair(false, context.appLanguageResourceContext().getString(R.string.shizuku_not_detected))
        return runShizukuCommandWithOutput("cmd package uninstall $packageName")
    }

    fun getPackageNameFromApk(path: String): String? {
        val pm = context.packageManager
        val pi = pm.getPackageArchiveInfo(path, 0)
        return pi?.packageName
    }

    fun installApkSilent(path: String, downgrade: Boolean): Pair<Boolean, String> {
        if (!hasShizuku()) return Pair(false, context.appLanguageResourceContext().getString(R.string.shizuku_not_detected))
        
        // We use 'cmd package install' with a piped stream (-S) from 'cat'.
        // 1. 'cat' runs as shell, which can read the FUSE filesystem (avoiding SELinux denials).
        // 2. 'cmd package install' is much faster than 'pm install' because it doesn't spin up a Dalvik VM.
        // 3. We avoid writing the APK to a temporary /data/local/tmp file, cutting disk I/O in half!
        
        val file = java.io.File(path)
        val size = file.length()
        
        if (size == 0L) {
            return Pair(false, "File not found or empty")
        }
        
        val cmd = if (downgrade) {
            "cat \"$path\" | cmd package install -r -d -S $size"
        } else {
            "cat \"$path\" | cmd package install -r -S $size"
        }
        
        return runShizukuCommandWithOutput(cmd)
    }

    // Shizuku calls cross a process boundary (binder). This used to run on every
    // single state update, so the answer is cached briefly instead.
    @Volatile private var shizukuCachedValue: Boolean = false
    @Volatile private var shizukuCachedAt: Long = 0L

    fun invalidateShizukuCache() {
        shizukuCachedAt = 0L
    }

    fun hasShizuku(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (shizukuCachedAt != 0L && now - shizukuCachedAt < 2000L) return shizukuCachedValue
        val result = try {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }
        shizukuCachedValue = result
        shizukuCachedAt = now
        return result
    }

    private val prefs = context.getSharedPreferences("sift_prefs", Context.MODE_PRIVATE)
    private var googleAccountEmail: String? = null
    private var driveService: Drive? = null
    
    val currentGoogleAccountEmail: String?
        get() = prefs.getString("google_drive_email", null)

    init {
        val email = prefs.getString("google_drive_email", null)
        if (email != null) {
            setGoogleAccount(email)
        }
    }

    fun setGoogleAccount(email: String?) {
        googleAccountEmail = email
        if (email != null) {
            val credential = GoogleAccountCredential.usingOAuth2(
                context, listOf(DriveScopes.DRIVE_FILE)
            )
            credential.selectedAccount = Account(email, "com.google")
            driveService = Drive.Builder(
                NetHttpTransport(),
                GsonFactory.getDefaultInstance(),
                credential
            ).setApplicationName("FILO").build()
            prefs.edit().putString("google_drive_email", email).apply()
        } else {
            driveService = null
            prefs.edit().remove("google_drive_email").apply()
        }
    }

    fun getPinnedFiles(): Set<String> {
        return prefs.getStringSet("pinned_files", emptySet()) ?: emptySet()
    }

    fun getHomeShortcuts(): List<HomeShortcut> {
        val raw = prefs.getString("home_shortcuts", null)
        if (raw == null) {
            val legacyPaths = getPinnedFiles()
            if (legacyPaths.isEmpty()) return emptyList()
            val migrated = legacyPaths.map { path ->
                val f = if (path.startsWith("/")) File(path) else null
                val isRemote = isRemoteLocationPath(path)
                val isFolder = isRemote || (f?.isDirectory == true)
                val name = when {
                    f != null -> f.name.ifBlank { "Internal storage" }
                    path == "drive" -> "Google Drive"
                    path == "mega" -> "MEGA"
                    path == "dropbox" -> "Dropbox"
                    else -> path.substringAfterLast('/').substringAfterLast(':').ifBlank { path }
                }
                val kind = when {
                    isRemote -> "remote"
                    isFolder -> "folder"
                    else -> inferShortcutKindFromName(name)
                }
                HomeShortcut(
                    path = path,
                    name = name,
                    kind = kind,
                    isFolder = isFolder,
                    isRemote = isRemote,
                    subtitle = if (f != null) f.parentFile?.name ?: "Storage" else "Remote",
                    pinnedAt = System.currentTimeMillis()
                )
            }
            saveHomeShortcuts(migrated)
            return migrated
        }
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<HomeShortcut>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val path = obj.optString("path", "").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name", "").ifBlank { path.substringAfterLast('/').ifBlank { path } }
                val isFolder = obj.optBoolean("isFolder", false)
                val isRemote = obj.optBoolean("isRemote", isRemoteLocationPath(path))
                val kind = obj.optString("kind", if (isFolder) "folder" else "file")
                val subtitle = obj.optString("subtitle", "")
                val pinnedAt = obj.optLong("pinnedAt", 0L)
                list.add(HomeShortcut(path, name, kind, isFolder, isRemote, subtitle, pinnedAt))
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun inferShortcutKindFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
        return when {
            ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg") -> "image"
            ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v") -> "video"
            ext in setOf("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus") -> "audio"
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") -> "archive"
            ext in setOf("apk", "apks", "xapk") -> "apk"
            ext in setOf("pdf", "doc", "docx", "txt", "json", "md", "csv", "tsv", "rtf", "odt", "xls", "xlsx", "xlsm", "ods", "ppt", "pptx", "pptm", "pps", "ppsx", "odp") -> "doc"
            else -> "file"
        }
    }

    private fun saveHomeShortcuts(shortcuts: List<HomeShortcut>) {
        val arr = JSONArray()
        for (s in shortcuts) {
            arr.put(
                JSONObject().apply {
                    put("path", s.path)
                    put("name", s.name)
                    put("kind", s.kind)
                    put("isFolder", s.isFolder)
                    put("isRemote", s.isRemote)
                    put("subtitle", s.subtitle)
                    put("pinnedAt", s.pinnedAt)
                }
            )
        }
        prefs.edit()
            .putString("home_shortcuts", arr.toString())
            .putStringSet("pinned_files", shortcuts.map { it.path }.toSet())
            .apply()
    }

    fun toggleHomeShortcut(shortcut: HomeShortcut): Boolean {
        val current = getHomeShortcuts().toMutableList()
        val existingIdx = current.indexOfFirst { it.path == shortcut.path }
        val added = if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            false
        } else {
            current.add(0, shortcut.copy(pinnedAt = if (shortcut.pinnedAt > 0L) shortcut.pinnedAt else System.currentTimeMillis()))
            true
        }
        saveHomeShortcuts(current)
        return added
    }

    fun removeHomeShortcut(path: String) {
        val current = getHomeShortcuts().filterNot { it.path == path }
        saveHomeShortcuts(current)
    }

    fun togglePin(path: String) {
        val current = getHomeShortcuts()
        if (current.any { it.path == path }) {
            removeHomeShortcut(path)
        } else {
            val f = if (path.startsWith("/")) File(path) else null
            val isRemote = isRemoteLocationPath(path)
            val isFolder = isRemote || (f?.isDirectory == true)
            val name = when {
                f != null -> f.name.ifBlank { "Internal storage" }
                path == "drive" -> "Google Drive"
                path == "mega" -> "MEGA"
                path == "dropbox" -> "Dropbox"
                else -> path.substringAfterLast('/').substringAfterLast(':').ifBlank { path }
            }
            toggleHomeShortcut(
                HomeShortcut(
                    path = path,
                    name = name,
                    kind = when {
                        isRemote -> "remote"
                        isFolder -> "folder"
                        else -> inferShortcutKindFromName(name)
                    },
                    isFolder = isFolder,
                    isRemote = isRemote,
                    subtitle = if (f != null) f.parentFile?.name ?: "Storage" else "Remote",
                    pinnedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun getLockedFiles(): Set<String> = prefs.getStringSet("locked_files", emptySet()) ?: emptySet()
    
    fun setLocked(path: String, locked: Boolean) {
        val current = getLockedFiles().toMutableSet()
        if (locked) current.add(path) else current.remove(path)
        prefs.edit().putStringSet("locked_files", current).apply()
    }
    
    fun isGlobalPasswordDefault(): Boolean = !prefs.contains("lock_password_hash")
    fun getGlobalPasswordHash(): String = prefs.getString("lock_password_hash", null) ?: hashPassword("0000")
    fun setGlobalPasswordHash(hash: String?) = prefs.edit().putString("lock_password_hash", hash).apply()
    fun isBiometricEnabled(): Boolean = prefs.getBoolean("lock_biometric_enabled", false)
    fun setBiometricEnabled(enabled: Boolean) = prefs.edit().putBoolean("lock_biometric_enabled", enabled).apply()
    fun isAppLockEnabled(): Boolean = prefs.getBoolean("app_lock_enabled", false)
    fun setAppLockEnabled(enabled: Boolean) = prefs.edit().putBoolean("app_lock_enabled", enabled).apply()

    private val shortDateFormatLocal = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    }
    private fun getShortDateFormat(): SimpleDateFormat = shortDateFormatLocal.get()!!

    // Fast day-bucket date formatter cache (avoids thousands of SimpleDateFormat calls per folder load)
    private val dayDateCache = java.util.concurrent.ConcurrentHashMap<Long, String>(512)
    @Volatile
    private var dayDateCacheLocaleTag: String = ""
    @Volatile
    private var dayDateCacheTzOffset: Int = 0

    private fun formatDayFast(lastModified: Long, dateFormat: SimpleDateFormat): String {
        if (lastModified <= 0L) return ""
        val localeTag = Locale.getDefault().toLanguageTag()
        val tzOffset = dateFormat.timeZone.getOffset(lastModified)
        if (localeTag != dayDateCacheLocaleTag || tzOffset != dayDateCacheTzOffset) {
            dayDateCache.clear()
            dayDateCacheLocaleTag = localeTag
            dayDateCacheTzOffset = tzOffset
        }
        val dayKey = (lastModified + tzOffset) / 86_400_000L
        dayDateCache[dayKey]?.let { return it }
        val formatted = dateFormat.format(Date(lastModified))
        if (dayDateCache.size > 4096) dayDateCache.clear()
        dayDateCache[dayKey] = formatted
        return formatted
    }

    private data class CachedCategory(
        val items: List<FileItem>,
        val timestampMs: Long,
        val volumeRoots: Set<String>
    )

    private val categoryMemoryCache = java.util.concurrent.ConcurrentHashMap<String, CachedCategory>()
    private val categoryCacheTtlMs = 45_000L

    fun invalidateCategoryCache() {
        categoryMemoryCache.clear()
    }

    private val extToTypeMap: Map<String, String> = HashMap<String, String>(96).apply {
        listOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg").forEach { put(it, "image") }
        listOf("mp4", "mkv", "avi", "mov", "webm", "wmv", "flv", "3gp", "ts", "m4v").forEach { put(it, "video") }
        listOf("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus", "wma", "amr").forEach { put(it, "audio") }
        listOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz").forEach { put(it, "archive") }
        listOf(
            "pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ppt", "pptx", "pptm",
            "pps", "ppsx", "xml", "html", "htm", "md", "csv", "tsv", "log", "yaml", "yml",
            "rtf", "odt", "ods", "odp", "epub", "cbz", "cbr", "ini", "conf", "properties", "toml"
        ).forEach { put(it, "doc") }
        listOf("apk", "apks", "xapk", "apkm", "aab").forEach { put(it, "apk") }
    }

    private fun fastLowerExtension(name: String, isFolder: Boolean): String {
        if (isFolder) return ""
        val dotIndex = name.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex >= name.length - 1) return ""
        val len = name.length - dotIndex - 1
        val chars = CharArray(len)
        for (i in 0 until len) {
            val c = name[dotIndex + 1 + i]
            chars[i] = if (c in 'A'..'Z') (c + 32) else c
        }
        return String(chars)
    }
    
    fun hashPassword(password: String): String {
        val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(password.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }


    fun logRecentAction(path: String, action: String) {
        if (!path.startsWith("/")) return
        try {
            val historyStr = prefs.getString("recent_actions", "[]")
            val history = JSONArray(historyStr)
            val newAction = JSONObject().apply {
                put("path", path)
                put("action", action)
                put("timestamp", System.currentTimeMillis())
            }
            
            val newHistory = JSONArray()
            newHistory.put(newAction)
            
            var addedCount = 1
            for (i in 0 until history.length()) {
                if (addedCount >= 30) break
                val item = history.getJSONObject(i)
                if (item.getString("path") != path) {
                    newHistory.put(item)
                    addedCount++
                }
            }
            prefs.edit().putString("recent_actions", newHistory.toString()).apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun createFolder(parentPath: String, name: String): Boolean = withContext(Dispatchers.IO) {
        if (parentPath == "recent" || parentPath == "pinned") return@withContext false
        if (parentPath.startsWith("drive_id:") || parentPath == "drive") {
            if (driveService == null) return@withContext false
            return@withContext try {
                val folder = com.google.api.services.drive.model.File().apply {
                    this.name = name
                    this.mimeType = "application/vnd.google-apps.folder"
                    if (parentPath != "drive") {
                        val parentId = parentPath.removePrefix("drive_id:")
                        this.parents = listOf(parentId)
                    }
                }
                driveService!!.files().create(folder).execute()
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
        if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(parentPath)) {
            return@withContext com.filo.filemanager.data.SafStorageHelper.createFolder(context, parentPath, name)
        }
        val actualPath = when {
            parentPath == "home" -> Environment.getExternalStorageDirectory().absolutePath
            parentPath == "sd" || parentPath == "sd/" -> com.filo.filemanager.data.StorageUtils.getSdCardPath(context) ?: parentPath
            else -> parentPath
        }
        if (actualPath.contains("Android/data") || actualPath.contains("Android/obb")) {
            if (hasShizuku()) {
                val fullPath = if (actualPath.endsWith("/")) actualPath + name else "$actualPath/$name"
                return@withContext runShizukuCommand("mkdir -p \"$fullPath\"")
            }
        }
        val newFolder = File(actualPath, name)
        if (!newFolder.exists()) {
            return@withContext newFolder.mkdirs()
        }
        return@withContext false
    }

    suspend fun createFile(parentPath: String, name: String): Boolean = withContext(Dispatchers.IO) {
        if (parentPath == "recent" || parentPath == "pinned") return@withContext false
        if (parentPath.startsWith("drive_id:") || parentPath == "drive") {
            if (driveService == null) return@withContext false
            return@withContext try {
                val file = com.google.api.services.drive.model.File().apply {
                    this.name = name
                    if (parentPath != "drive") {
                        val parentId = parentPath.removePrefix("drive_id:")
                        this.parents = listOf(parentId)
                    }
                }
                driveService!!.files().create(file).execute()
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
        if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(parentPath)) {
            return@withContext com.filo.filemanager.data.SafStorageHelper.createFile(context, parentPath, name)
        }
        val actualPath = when {
            parentPath == "home" -> Environment.getExternalStorageDirectory().absolutePath
            parentPath == "sd" || parentPath == "sd/" -> com.filo.filemanager.data.StorageUtils.getSdCardPath(context) ?: parentPath
            else -> parentPath
        }
        val newFile = File(actualPath, name)
        if (!newFile.exists()) {
            return@withContext try {
                newFile.createNewFile()
            } catch (e: Exception) {
                false
            }
        }
        return@withContext false
    }

    suspend fun getFiles(location: String, showHidden: Boolean = false, skipSort: Boolean = false): List<FileItem> = withContext(Dispatchers.IO) {
        val pinned = getPinnedFiles()
        val locked = getLockedFiles()
        
        if (location == "drive" || location.startsWith("drive_id:")) {
            if (driveService != null) {
                return@withContext fetchDriveFiles(pinned, location)
            } else {
                return@withContext emptyList()
            }
        }

        val dateFormat = getShortDateFormat()
        
        if (location == "pinned") {
            val items = pinned.mapNotNull { path ->
                if (path.startsWith("drive_id:")) null else {
                    val f = File(path)
                    if (f.exists()) fileToItem(f, 0, pinned, locked, dateFormat) else null
                }
            }.mapIndexed { index, item -> item.copy(id = index + 1) }
            return@withContext if (skipSort) items else items.sortedWith(compareBy({ !it.isPinned }, { !it.type.equals("folder") }, { it.name.lowercase() }))
        }

        if (location == "recent") {
            val items = mutableListOf<FileItem>()
            var idCounter = 1
            try {
                val historyStr = prefs.getString("recent_actions", "[]")
                val history = JSONArray(historyStr)
                for (i in 0 until history.length()) {
                    val item = history.getJSONObject(i)
                    val path = item.getString("path")
                    val action = item.getString("action")
                    val timestamp = item.getLong("timestamp")
                    
                    val file = File(path)
                    if (!file.exists() && !path.startsWith("drive_id:")) continue
                    val name = if (file.exists()) file.name else path.substringAfterLast("/")
                    val isFolder = file.exists() && file.isDirectory
                    val ext = file.extension.lowercase(Locale.getDefault())

                    val type = when {
                        isFolder -> "folder"
                        ext in listOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg") -> "image"
                        ext in listOf("mp4", "mkv", "avi", "mov", "webm") -> "video"
                        ext in listOf("mp3", "wav", "ogg", "flac", "m4a") -> "audio"
                        ext in listOf("zip", "rar", "7z", "tar", "gz") -> "archive"
                        ext in listOf("pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ods", "ppt", "pptx", "pptm", "pps", "ppsx", "odp", "csv", "tsv", "rtf", "odt") -> "doc"
                        ext == "apk" -> "apk"
                        else -> "file"
                    }
                    val kind = when (type) {
                        "folder" -> "folder"
                        "image", "video", "audio" -> "media"
                        "archive" -> "archive"
                        "doc" -> "doc"
                        else -> "file"
                    }
                    
                    val diff = System.currentTimeMillis() - timestamp
                    val timeStr = when {
                        diff < 60_000 -> "Just now"
                        diff < 3600_000 -> "${diff / 60_000} mins ago"
                        diff < 86400_000 -> "${diff / 3600_000} hours ago"
                        else -> "${diff / 86400_000} days ago"
                    }
                    
                    val displayAction = action.replace("Explored", "Visited")
                    val durationStr: String? = if (type == "video") videoDurationCache[file.absolutePath] else null
                    
                    items.add(
                        FileItem(
                            id = idCounter++,
                            path = path,
                            name = name,
                            type = type,
                            kind = kind,
                            size = displayAction,
                            changed = timeStr,
                            owner = "Me",
                            isPinned = pinned.contains(path),
                            isLocked = locked.contains(path),
                            isEmptyFolder = false,
                            sizeBytes = 0,
                            lastModified = timestamp,
                            duration = durationStr
                        )
                    )
                }

                if (items.isEmpty()) {
                    val fallbackDirs = listOfNotNull(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        Environment.getExternalStorageDirectory()
                    )
                    val candidateFiles = mutableListOf<File>()
                    for (dir in fallbackDirs) {
                        if (dir.exists() && dir.canRead()) {
                            dir.listFiles()?.let { candidateFiles.addAll(it) }
                        }
                    }
                    val sorted = candidateFiles
                        .filter { !it.name.startsWith(".") && it.exists() }
                        .distinctBy { it.absolutePath }
                        .sortedByDescending { it.lastModified() }
                        .take(15)

                    for (file in sorted) {
                        items.add(fileToItem(file, idCounter++, pinned, locked, dateFormat))
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return@withContext items
        }

        val resolvedLocation = if (location == "sd" || location == "sd/" || location == "sd:") {
            com.filo.filemanager.data.StorageUtils.getSdCardPath(context) ?: location
        } else {
            location
        }
        if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(resolvedLocation)) {
            val safItems = com.filo.filemanager.data.SafStorageHelper.listSafFiles(
                context = context,
                location = resolvedLocation,
                showHidden = showHidden,
                pinned = pinned,
                locked = locked,
                dateFormat = dateFormat
            )
            return@withContext if (skipSort) safItems else safItems.sortedWith(compareBy({ !it.isPinned }, { !it.type.equals("folder") }, { it.name.lowercase() }))
        }
        if (resolvedLocation.contains("Android/data") || resolvedLocation.contains("Android/obb")) {
            val restrictedItems = listRestrictedFiles(resolvedLocation, dateFormat)
            if (restrictedItems != null) return@withContext restrictedItems
        }

        val primaryRoot = when (resolvedLocation) {
            "home" -> Environment.getExternalStorageDirectory()
            else -> File(resolvedLocation)
        }
        val candidateDirs = buildList {
            add(primaryRoot)
            if (resolvedLocation.startsWith("/mnt/media_rw/")) {
                add(File(resolvedLocation.replace("/mnt/media_rw/", "/storage/")))
            } else if (resolvedLocation.startsWith("/storage/")) {
                add(File(resolvedLocation.replace("/storage/", "/mnt/media_rw/")))
            }
        }

        // Fast NIO single-pass directory scan with parallel chunked stat for large folders
        for (dir in candidateDirs) {
            try {
                if (!dir.exists() || !dir.isDirectory) continue
                val entries = ArrayList<Pair<java.nio.file.Path, String>>(128)
                java.nio.file.Files.newDirectoryStream(dir.toPath()).use { stream ->
                    for (entry in stream) {
                        val name = entry.fileName?.toString() ?: continue
                        if (!showHidden && name.startsWith(".")) continue
                        entries.add(entry to name)
                    }
                }
                if (entries.isEmpty()) return@withContext emptyList()

                fun statEntry(entry: java.nio.file.Path, name: String, id: Int): FileItem {
                    val fullPath = entry.toAbsolutePath().toString()
                    var isFolder = false
                    var sizeBytes = 0L
                    var lastMod = 0L
                    try {
                        val attrs = java.nio.file.Files.readAttributes(
                            entry,
                            java.nio.file.attribute.BasicFileAttributes::class.java,
                            java.nio.file.LinkOption.NOFOLLOW_LINKS
                        )
                        isFolder = if (attrs.isSymbolicLink) {
                            entry.toFile().isDirectory
                        } else {
                            attrs.isDirectory
                        }
                        if (!isFolder) sizeBytes = attrs.size()
                        lastMod = attrs.lastModifiedTime().toMillis()
                    } catch (_: Exception) {
                        val f = entry.toFile()
                        isFolder = f.isDirectory
                        if (!isFolder) sizeBytes = f.length()
                        lastMod = f.lastModified()
                    }
                    return buildFileItemFast(
                        id = id,
                        fullPath = fullPath,
                        name = name,
                        isFolder = isFolder,
                        sizeBytes = sizeBytes,
                        lastModified = lastMod,
                        pinned = pinned,
                        locked = locked,
                        dateFormat = dateFormat
                    )
                }

                val nioItems = if (entries.size <= 32) {
                    val list = ArrayList<FileItem>(entries.size)
                    for (idx in entries.indices) {
                        val (entry, name) = entries[idx]
                        list.add(statEntry(entry, name, idx + 1))
                    }
                    list
                } else {
                    val workerCount = 4
                    val chunkSize = (entries.size + workerCount - 1) / workerCount
                    coroutineScope {
                        val chunkOffsets = (0 until entries.size step chunkSize).toList()
                        chunkOffsets.map { start ->
                            val end = minOf(start + chunkSize, entries.size)
                            async(Dispatchers.IO) {
                                val localFormat = getShortDateFormat()
                                val sub = ArrayList<FileItem>(end - start)
                                for (idx in start until end) {
                                    val (entry, name) = entries[idx]
                                    val fullPath = entry.toAbsolutePath().toString()
                                    var isFolder = false
                                    var sizeBytes = 0L
                                    var lastMod = 0L
                                    try {
                                        val attrs = java.nio.file.Files.readAttributes(
                                            entry,
                                            java.nio.file.attribute.BasicFileAttributes::class.java,
                                            java.nio.file.LinkOption.NOFOLLOW_LINKS
                                        )
                                        isFolder = if (attrs.isSymbolicLink) entry.toFile().isDirectory else attrs.isDirectory
                                        if (!isFolder) sizeBytes = attrs.size()
                                        lastMod = attrs.lastModifiedTime().toMillis()
                                    } catch (_: Exception) {
                                        val f = entry.toFile()
                                        isFolder = f.isDirectory
                                        if (!isFolder) sizeBytes = f.length()
                                        lastMod = f.lastModified()
                                    }
                                    sub.add(
                                        buildFileItemFast(
                                            id = idx + 1,
                                            fullPath = fullPath,
                                            name = name,
                                            isFolder = isFolder,
                                            sizeBytes = sizeBytes,
                                            lastModified = lastMod,
                                            pinned = pinned,
                                            locked = locked,
                                            dateFormat = localFormat
                                        )
                                    )
                                }
                                sub
                            }
                        }.awaitAll().flatten()
                    }
                }

                return@withContext if (skipSort) {
                    nioItems
                } else {
                    nioItems.sortedWith(compareBy({ !it.isPinned }, { !it.type.equals("folder") }, { it.name.lowercase() }))
                }
            } catch (_: Exception) {
                // Fall through to File.listFiles / Shizuku / MediaStore fallbacks
            }
        }

        var rawFiles: Array<File>? = null
        for (dir in candidateDirs) {
            rawFiles = dir.listFiles()
            if (rawFiles != null) break
        }
        if (rawFiles == null && hasShizuku()) {
            val shizukuItems = listRestrictedFiles(resolvedLocation, dateFormat)
            if (!shizukuItems.isNullOrEmpty()) return@withContext shizukuItems
        }
        if (rawFiles == null) {
            val mediaStoreItems = listMediaStoreFiles(resolvedLocation, dateFormat)
            if (!mediaStoreItems.isNullOrEmpty()) return@withContext mediaStoreItems
        }
        val fallbackFiles = rawFiles ?: return@withContext emptyList()
        val items = ArrayList<FileItem>(fallbackFiles.size)
        var idCounter = 1
        for (file in fallbackFiles) {
            if (!showHidden && file.name.startsWith(".")) continue
            items.add(fileToItem(file, idCounter++, pinned, locked, dateFormat))
        }
        if (skipSort) items else items.sortedWith(compareBy({ !it.isPinned }, { !it.type.equals("folder") }, { it.name.lowercase() }))
    }

    private fun buildFileItemFast(
        id: Int,
        fullPath: String,
        name: String,
        isFolder: Boolean,
        sizeBytes: Long,
        lastModified: Long,
        pinned: Set<String>,
        locked: Set<String>,
        dateFormat: SimpleDateFormat
    ): FileItem {
        val ext = fastLowerExtension(name, isFolder)
        val type = if (isFolder) "folder" else (extToTypeMap[ext] ?: "file")

        val kind = when (type) {
            "folder" -> "folder"
            "image", "video", "audio" -> "media"
            "archive" -> "archive"
            "doc" -> "doc"
            else -> "file"
        }

        val sizeStr = if (isFolder) "" else formatSize(sizeBytes)
        val changedStr = if (lastModified > 0L) formatDayFast(lastModified, dateFormat) else ""
        val durationStr: String? = if (type == "video") videoDurationCache[fullPath] else null

        return FileItem(
            id = id,
            path = fullPath,
            name = name,
            type = type,
            kind = kind,
            size = sizeStr,
            changed = changedStr,
            owner = "Me",
            isPinned = pinned.contains(fullPath),
            isLocked = locked.contains(fullPath),
            isEmptyFolder = false,
            sizeBytes = sizeBytes,
            lastModified = lastModified,
            duration = durationStr,
            folderItemCount = null
        )
    }

    private fun fileToItem(file: File, id: Int, pinned: Set<String>, locked: Set<String>, dateFormat: SimpleDateFormat): FileItem {
        val isFolder = file.isDirectory
        val lastMod = file.lastModified()
        val sizeBytes = if (isFolder) 0L else file.length()
        return buildFileItemFast(
            id = id,
            fullPath = file.absolutePath,
            name = file.name,
            isFolder = isFolder,
            sizeBytes = sizeBytes,
            lastModified = lastMod,
            pinned = pinned,
            locked = locked,
            dateFormat = dateFormat
        )
    }

    suspend fun searchLocalFiles(baseLocation: String, query: String, showHidden: Boolean = false): List<FileItem> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        if (baseLocation == "mega" || baseLocation.startsWith("mega_id:") || baseLocation.startsWith("smb_") || baseLocation.startsWith("ftp_") || baseLocation.startsWith("sftp_") || baseLocation.startsWith("webdav_") || baseLocation.startsWith("nextcloud_") || baseLocation == "dropbox" || baseLocation.startsWith("dropbox_id:") || baseLocation == "drive" || baseLocation.startsWith("drive_id:") || baseLocation == "recent" || baseLocation == "pinned") {
            return@withContext emptyList()
        }

        val pinned = getPinnedFiles()
        val locked = getLockedFiles()
        val dateFormat = getShortDateFormat()

        val extStorageRoot = Environment.getExternalStorageDirectory().absolutePath
        val mountedRoots = com.filo.filemanager.data.StorageUtils.getAllMountedStorageRoots(context)
        val sdRoot = com.filo.filemanager.data.StorageUtils.getSdCardPath(context)
        val searchAllStorages = baseLocation == "home" || baseLocation.startsWith("category/")

        val searchRoots = LinkedHashSet<File>()
        when {
            searchAllStorages -> {
                for (vol in mountedRoots) {
                    val f = File(vol.path)
                    if (f.exists() && f.isDirectory) searchRoots.add(f)
                }
                if (searchRoots.isEmpty()) {
                    searchRoots.add(File(extStorageRoot))
                    if (!sdRoot.isNullOrEmpty()) {
                        val sdFile = File(sdRoot)
                        if (sdFile.exists() && sdFile.isDirectory) searchRoots.add(sdFile)
                    }
                }
            }
            baseLocation == "sd" || baseLocation == "sd/" || baseLocation == "sd:" -> {
                val nonPrimary = mountedRoots.filter { !it.isPrimary }
                for (vol in nonPrimary) {
                    val f = File(vol.path)
                    if (f.exists() && f.isDirectory) searchRoots.add(f)
                }
                if (searchRoots.isEmpty() && !sdRoot.isNullOrEmpty()) {
                    val sdFile = File(sdRoot)
                    if (sdFile.exists() && sdFile.isDirectory) searchRoots.add(sdFile)
                }
            }
            else -> {
                val rootDir = File(baseLocation)
                if (rootDir.exists() && rootDir.isDirectory) searchRoots.add(rootDir)
            }
        }
        if (searchRoots.isEmpty()) return@withContext emptyList()

        val results = mutableListOf<FileItem>()
        val seenPaths = HashSet<String>(256)
        var idCounter = 1
        var processed = 0

        val stack = ArrayDeque<File>()
        for (root in searchRoots) {
            stack.addLast(root)
        }

        while (stack.isNotEmpty() && isActive) {
            val dir = stack.removeLast()
            val children = try { dir.listFiles() } catch (_: Exception) { null } ?: continue

            for (child in children) {
                if (!isActive) break
                processed++
                if (processed % 256 == 0) yield()

                val childName = child.name
                if (!showHidden && childName.startsWith(".")) continue
                if (childName == ".filo_trash" || childName == ".filo_vault") continue

                val childPath = child.absolutePath
                val isRestrictedAndroidSub = (childName == "data" || childName == "obb") &&
                    child.parentFile?.name == "Android"
                if (isRestrictedAndroidSub) continue

                if (childName.contains(cleanQuery, ignoreCase = true) && seenPaths.add(childPath)) {
                    results.add(fileToItem(child, idCounter++, pinned, locked, dateFormat))
                }

                if (child.isDirectory) {
                    stack.addLast(child)
                }
            }
        }

        // Merge MediaStore.Files results so documents (PDF/DOCX/etc.) indexed by MediaStore
        // are always found even if a directory listing was skipped or restricted.
        try {
            val rootPrefixes = searchRoots.map { r ->
                val p = r.absolutePath
                if (p.endsWith("/")) p else "$p/"
            }
            val uri = android.provider.MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                android.provider.MediaStore.MediaColumns.DATA,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.SIZE,
                android.provider.MediaStore.MediaColumns.DATE_MODIFIED
            )
            val selection = "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
            val selectionArgs = arrayOf("%$cleanQuery%")
            context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
                val dataCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                val nameCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.SIZE)
                val modCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATE_MODIFIED)

                while (cursor.moveToNext() && isActive) {
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    if (path.isNullOrEmpty()) continue
                    if (path.contains("/Android/data/") || path.contains("/Android/obb/") ||
                        path.contains("/.filo_trash") || path.contains("/.filo_vault")
                    ) continue
                    if (!showHidden && path.contains("/.")) continue
                    val inScope = rootPrefixes.any { prefix -> path.startsWith(prefix) }
                    if (!inScope) continue

                    val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: path.substringAfterLast('/')
                    if (!name.contains(cleanQuery, ignoreCase = true)) continue
                    if (!showHidden && name.startsWith(".")) continue
                    if (!seenPaths.add(path)) continue

                    val file = File(path)
                    if (file.exists()) {
                        results.add(fileToItem(file, idCounter++, pinned, locked, dateFormat))
                    } else {
                        val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                        val lastMod = if (modCol >= 0) cursor.getLong(modCol) * 1000L else 0L
                        results.add(
                            buildFileItemFast(
                                id = idCounter++,
                                fullPath = path,
                                name = name,
                                isFolder = false,
                                sizeBytes = sizeBytes,
                                lastModified = lastMod,
                                pinned = pinned,
                                locked = locked,
                                dateFormat = dateFormat
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        results
    }

    suspend fun getFileDetails(path: String): FileDetails = withContext(Dispatchers.IO) {
        val file = File(path)
        val isFolder = file.isDirectory
        val ext = file.extension.lowercase(Locale.getDefault())
        val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
        
        var itemCount: Int? = null
        var totalSize = file.length()
        var resolution: String? = null
        var duration: String? = null
        val format = ext.uppercase(Locale.getDefault()).takeIf { it.isNotEmpty() }

        if (isFolder) {
            var filesCount = 0
            fun calculateDirSize(dir: File): Long {
                var size = 0L
                val children = dir.listFiles()
                if (children != null) {
                    for (child in children) {
                        if (child.isFile) {
                            size += child.length()
                            filesCount++
                        } else {
                            size += calculateDirSize(child)
                            filesCount++
                        }
                    }
                }
                return size
            }
            totalSize = calculateDirSize(file)
            itemCount = filesCount
        } else {
            if (ext in listOf("jpg", "jpeg", "png", "webp", "bmp")) {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, options)
                if (options.outWidth > 0 && options.outHeight > 0) {
                    resolution = "${options.outWidth} x ${options.outHeight}"
                }
            } else if (ext in listOf("mp4", "mkv", "avi", "mov", "mp3", "wav", "m4a", "ogg")) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(path)
                    val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    if (width != null && height != null) {
                        resolution = "$width x $height"
                    }
                    val timeMillis = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    if (timeMillis != null) {
                        val secs = (timeMillis / 1000) % 60
                        val mins = (timeMillis / (1000 * 60)) % 60
                        val hours = timeMillis / (1000 * 60 * 60)
                        duration = if (hours > 0) String.format("%02d:%02d:%02d", hours, mins, secs)
                                   else String.format("%02d:%02d", mins, secs)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    try { retriever.release() } catch (e: Exception) {}
                }
            }
        }

        FileDetails(
            name = file.name,
            path = file.absolutePath,
            isFolder = isFolder,
            size = formatSize(totalSize),
            changed = dateFormat.format(Date(file.lastModified())),
            owner = "Me",
            itemCount = itemCount,
            resolution = resolution,
            duration = duration,
            format = format
        )
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var digitGroups = 0
        while (value >= 1024.0 && digitGroups < units.size - 1) {
            value /= 1024.0
            digitGroups++
        }
        val rounded = ((value * 100.0) + 0.5).toLong()
        val whole = rounded / 100L
        val frac = rounded % 100L
        val fracStr = if (frac < 10L) "0$frac" else "$frac"
        return "$whole.$fracStr ${units[digitGroups]}"
    }

    private fun calculateTotalSize(paths: List<String>): Long {
        var total = 0L
        paths.forEach { path ->
            val file = File(path)
            if (file.exists()) {
                if (file.isDirectory) {
                    file.walkTopDown().forEach { if (it.isFile) total += it.length() }
                } else {
                    total += file.length()
                }
            }
        }
        return total
    }

    private suspend fun copyRecursivelyWithProgress(
        source: File,
        dest: File,
        onProgress: (Long) -> Unit,
        checkPause: suspend () -> Unit
    ) {
        if (source.isDirectory) {
            dest.mkdirs()
            source.listFiles()?.forEach { child ->
                copyRecursivelyWithProgress(child, File(dest, child.name), onProgress, checkPause)
            }
        } else {
            source.inputStream().use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } >= 0) {
                        checkPause()
                        output.write(buffer, 0, bytesRead)
                        onProgress(bytesRead.toLong())
                    }
                }
            }
        }
    }

    suspend fun copyFiles(
        sourcePaths: List<String>, 
        destDir: String, 
        onProgress: (Float) -> Unit = {},
        checkPause: suspend () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        invalidateCategoryCache()
        if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(destDir)) {
            com.filo.filemanager.data.SafStorageHelper.copyFilesToSaf(
                context = context,
                sourcePaths = sourcePaths,
                destSafLocation = destDir,
                onProgress = onProgress,
                checkPause = checkPause,
                deleteSourceAfter = false
            )
            return@withContext
        }
        val destIsDrive = destDir == "drive" || destDir.startsWith("drive_id:")
        val destParentId = if (destDir == "drive") "root" else destDir.removePrefix("drive_id:")

        val totalBytes = calculateTotalSize(sourcePaths)
        var copiedBytes = 0L
        
        val dest = if (!destIsDrive) {
            when (destDir) {
                "home" -> Environment.getExternalStorageDirectory()
                "recent" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                else -> File(destDir)
            }
        } else null

        val isDestRestricted = if (destIsDrive) false else destDir.contains("Android/data") || destDir.contains("Android/obb")
        val createdFiles = mutableListOf<String>()

        try {
            sourcePaths.forEach { path ->
                val sourceIsDrive = path.startsWith("drive_id:")
                val sourceId = if (sourceIsDrive) path.removePrefix("drive_id:") else ""
                val sourceName = path.substringAfterLast("/")
                
                checkPause()

                if (sourceIsDrive && destIsDrive) {
                    if (driveService != null) {
                        val newFile = com.google.api.services.drive.model.File()
                        newFile.parents = listOf(destParentId)
                        driveService!!.files().copy(sourceId, newFile).execute()
                        createdFiles.add("drive_id:$sourceId")
                    }
                } else if (sourceIsDrive && !destIsDrive) {
                    if (driveService != null) {
                        val driveFile = driveService!!.files().get(sourceId).setSupportsAllDrives(true).setFields("name, size, mimeType").execute()
                        val actualName = driveFile.name ?: sourceName.replace(":", "_")
                        val size = driveFile.size ?: 0L
                        val destPath = File(dest, actualName).absolutePath
                        val isGoogleDoc = driveFile.mimeType?.startsWith("application/vnd.google-apps.") == true
                        
                        if (isDestRestricted && hasShizuku()) {
                            val tempFile = File(context.cacheDir, actualName)
                            if (size == 0L || isGoogleDoc) {
                                tempFile.createNewFile()
                            } else {
                                val outputStream = java.io.FileOutputStream(tempFile)
                                driveService!!.files().get(sourceId).setSupportsAllDrives(true).executeMediaAndDownloadTo(outputStream)
                                outputStream.close()
                            }
                            val success = runShizukuCommand("cp \"${tempFile.absolutePath}\" \"$destPath\"")
                            tempFile.delete()
                            if (success) createdFiles.add(destPath)
                        } else {
                            val outputFile = File(destPath)
                            if (size == 0L || isGoogleDoc) {
                                outputFile.createNewFile()
                            } else {
                                val outputStream = java.io.FileOutputStream(outputFile)
                                driveService!!.files().get(sourceId).setSupportsAllDrives(true).executeMediaAndDownloadTo(outputStream)
                                outputStream.close()
                            }
                            createdFiles.add(destPath)
                        }
                    }
                } else if (!sourceIsDrive && destIsDrive) {
                    if (driveService != null) {
                        val sourceFile = File(path)
                        if (sourceFile.exists()) {
                            val fileContent = com.google.api.client.http.FileContent("application/octet-stream", sourceFile)
                            val driveFile = com.google.api.services.drive.model.File()
                            driveFile.name = sourceName
                            driveFile.parents = listOf(destParentId)
                            driveService!!.files().create(driveFile, fileContent).execute()
                            createdFiles.add(path)
                        }
                    }
                } else if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(path) && dest != null) {
                    com.filo.filemanager.data.SafStorageHelper.copySafToLocal(
                        context = context,
                        safPath = path,
                        destDir = dest,
                        checkPause = checkPause,
                        deleteSourceAfter = false
                    )
                } else {
                    val isSourceRestricted = path.contains("Android/data") || path.contains("Android/obb")
                    val destPath = File(dest, sourceName).absolutePath

                    if ((isSourceRestricted || isDestRestricted) && hasShizuku()) {
                        val success = runShizukuCommand("cp -r \"$path\" \"$destPath\"")
                        if (success) createdFiles.add(destPath)
                    } else {
                        val sourceFile = File(path)
                        if (sourceFile.exists()) {
                            val targetFile = File(destPath)
                            createdFiles.add(destPath)
                            copyRecursivelyWithProgress(sourceFile, targetFile, { bytesRead ->
                                copiedBytes += bytesRead
                                if (totalBytes > 0) {
                                    onProgress(copiedBytes.toFloat() / totalBytes.toFloat())
                                }
                            }, checkPause)
                        }
                    }
                }
            }
            onProgress(1f)
        } catch (e: kotlinx.coroutines.CancellationException) {
            createdFiles.forEach { path ->
                if (!path.startsWith("drive_id:")) {
                    if (isDestRestricted && hasShizuku()) {
                        runShizukuCommand("rm -rf \"$path\"")
                    } else {
                        File(path).deleteRecursively()
                    }
                }
            }
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun moveFiles(
        sourcePaths: List<String>, 
        destDir: String, 
        onProgress: (Float) -> Unit = {},
        checkPause: suspend () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        invalidateCategoryCache()
        if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(destDir)) {
            com.filo.filemanager.data.SafStorageHelper.copyFilesToSaf(
                context = context,
                sourcePaths = sourcePaths,
                destSafLocation = destDir,
                onProgress = onProgress,
                checkPause = checkPause,
                deleteSourceAfter = true
            )
            return@withContext
        }
        val destIsDrive = destDir == "drive" || destDir.startsWith("drive_id:")
        val destParentId = if (destDir == "drive") "root" else destDir.removePrefix("drive_id:")

        val totalBytes = calculateTotalSize(sourcePaths)
        var copiedBytes = 0L
        
        val dest = if (!destIsDrive) {
            when (destDir) {
                "home" -> Environment.getExternalStorageDirectory()
                "recent" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                else -> File(destDir)
            }
        } else null

        val isDestRestricted = if (destIsDrive) false else destDir.contains("Android/data") || destDir.contains("Android/obb")
        val createdFiles = mutableListOf<String>()

        try {
            sourcePaths.forEach { path ->
                val sourceIsDrive = path.startsWith("drive_id:")
                val sourceId = if (sourceIsDrive) path.removePrefix("drive_id:") else ""
                val sourceName = path.substringAfterLast("/")
                
                checkPause()

                if (sourceIsDrive && destIsDrive) {
                    if (driveService != null) {
                        val file = driveService!!.files().get(sourceId).setFields("parents").execute()
                        val previousParents = file.parents?.joinToString(",")
                        driveService!!.files().update(sourceId, null)
                            .setAddParents(destParentId)
                            .setRemoveParents(previousParents)
                            .setFields("id, parents")
                            .execute()
                    }
                } else if (sourceIsDrive && !destIsDrive) {
                    if (driveService != null) {
                        val driveFile = driveService!!.files().get(sourceId).setSupportsAllDrives(true).setFields("name, size, mimeType").execute()
                        val actualName = driveFile.name ?: sourceName.replace(":", "_")
                        val size = driveFile.size ?: 0L
                        val destPath = File(dest, actualName).absolutePath
                        val isGoogleDoc = driveFile.mimeType?.startsWith("application/vnd.google-apps.") == true
                        
                        if (isDestRestricted && hasShizuku()) {
                            val tempFile = File(context.cacheDir, actualName)
                            if (size == 0L || isGoogleDoc) {
                                tempFile.createNewFile()
                            } else {
                                val outputStream = java.io.FileOutputStream(tempFile)
                                driveService!!.files().get(sourceId).setSupportsAllDrives(true).executeMediaAndDownloadTo(outputStream)
                                outputStream.close()
                            }
                            val success = runShizukuCommand("cp \"${tempFile.absolutePath}\" \"$destPath\"")
                            tempFile.delete()
                            if (success) {
                                driveService!!.files().delete(sourceId).setSupportsAllDrives(true).execute()
                                createdFiles.add(destPath)
                            }
                        } else {
                            val outputFile = File(destPath)
                            if (size == 0L || isGoogleDoc) {
                                outputFile.createNewFile()
                            } else {
                                val outputStream = java.io.FileOutputStream(outputFile)
                                driveService!!.files().get(sourceId).setSupportsAllDrives(true).executeMediaAndDownloadTo(outputStream)
                                outputStream.close()
                            }
                            driveService!!.files().delete(sourceId).setSupportsAllDrives(true).execute()
                            createdFiles.add(destPath)
                        }
                    }
                } else if (!sourceIsDrive && destIsDrive) {
                    if (driveService != null) {
                        val sourceFile = File(path)
                        if (sourceFile.exists()) {
                            val fileContent = com.google.api.client.http.FileContent("application/octet-stream", sourceFile)
                            val driveFile = com.google.api.services.drive.model.File()
                            driveFile.name = sourceName
                            driveFile.parents = listOf(destParentId)
                            driveService!!.files().create(driveFile, fileContent).execute()
                            sourceFile.deleteRecursively()
                            createdFiles.add(path)
                        }
                    }
                } else if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(path) && dest != null) {
                    com.filo.filemanager.data.SafStorageHelper.copySafToLocal(
                        context = context,
                        safPath = path,
                        destDir = dest,
                        checkPause = checkPause,
                        deleteSourceAfter = true
                    )
                } else {
                    val isSourceRestricted = path.contains("Android/data") || path.contains("Android/obb")
                    val destPath = File(dest, sourceName).absolutePath

                    if ((isSourceRestricted || isDestRestricted) && hasShizuku()) {
                        val success = runShizukuCommand("mv \"$path\" \"$destPath\"")
                        if (success) createdFiles.add(destPath)
                    } else {
                        val sourceFile = File(path)
                        if (sourceFile.exists()) {
                            val targetFile = File(destPath)
                            if (sourceFile.renameTo(targetFile)) {
                                createdFiles.add(destPath)
                                copiedBytes += sourceFile.length()
                                if (totalBytes > 0) {
                                    onProgress(copiedBytes.toFloat() / totalBytes.toFloat())
                                }
                            } else {
                                createdFiles.add(destPath)
                                copyRecursivelyWithProgress(sourceFile, targetFile, { bytesRead ->
                                    copiedBytes += bytesRead
                                    if (totalBytes > 0) {
                                        onProgress(copiedBytes.toFloat() / totalBytes.toFloat())
                                    }
                                }, checkPause)
                                sourceFile.deleteRecursively()
                            }
                        }
                    }
                }
            }
            onProgress(1f)
        } catch (e: kotlinx.coroutines.CancellationException) {
            createdFiles.forEach { path ->
                if (!path.startsWith("drive_id:")) {
                    if (isDestRestricted && hasShizuku()) {
                        runShizukuCommand("rm -rf \"$path\"")
                    } else {
                        File(path).deleteRecursively()
                    }
                }
            }
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun renameFile(path: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        invalidateCategoryCache()
        if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(path)) {
            return@withContext com.filo.filemanager.data.SafStorageHelper.rename(context, path, newName)
        }
        if (path.startsWith("drive_id:")) {
            val fileId = path.removePrefix("drive_id:")
            try {
                val driveFile = com.google.api.services.drive.model.File().apply {
                    name = newName
                }
                driveService?.files()?.update(fileId, driveFile)?.execute()
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        } else {
            if (path.contains("Android/data") || path.contains("Android/obb")) {
                if (hasShizuku()) {
                    val file = File(path)
                    val parent = file.parentFile?.absolutePath ?: path.substringBeforeLast("/")
                    val targetPath = if (parent.endsWith("/")) parent + newName else "$parent/$newName"
                    return@withContext runShizukuCommand("mv \"$path\" \"$targetPath\"")
                }
            }
            val file = File(path)
            if (file.exists()) {
                val newFile = File(file.parentFile, newName)
                file.renameTo(newFile)
            } else {
                false
            }
        }
    }
    var currentDrivePickedIds: Set<String>? = null

    private suspend fun fetchDriveFiles(pinned: Set<String>, location: String): List<FileItem> = withContext(Dispatchers.IO) {
        val locked = getLockedFiles()
        val query = if (location == "drive") {
            "trashed = false"
        } else {
            val folderId = location.removePrefix("drive_id:")
            "trashed = false and '$folderId' in parents"
        }
        
        val result = driveService!!.files().list()
            .setSpaces("drive")
            .setQ(query)
            .setFields("nextPageToken, files(id, name, mimeType, size, modifiedTime, owners, thumbnailLink)")
            .execute()
            var driveFiles = result.files ?: emptyList()
            if (location == "drive" && currentDrivePickedIds != null) {
                driveFiles = driveFiles.filter { it.id in currentDrivePickedIds!! }
            }
            val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
            
            val items = mutableListOf<FileItem>()
            var idCounter = 1000
            
            for (file in driveFiles) {
                val isFolder = file.mimeType == "application/vnd.google-apps.folder"
                val name = file.name ?: "Unknown"
                val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
                
                val type = when {
                    isFolder -> "folder"
                    file.mimeType?.startsWith("image/") == true -> "image"
                    file.mimeType?.startsWith("video/") == true -> "video"
                    file.mimeType?.startsWith("audio/") == true -> "audio"
                    file.mimeType?.contains("pdf") == true -> "doc"
                    file.mimeType?.contains("document") == true -> "doc"
                    ext in listOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg") -> "image"
                    ext in listOf("mp4", "mkv", "avi", "mov", "webm") -> "video"
                    ext in listOf("mp3", "wav", "ogg", "flac", "m4a") -> "audio"
                    ext in listOf("zip", "rar", "7z", "tar", "gz") -> "archive"
                    ext in listOf("pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ods", "ppt", "pptx", "pptm", "pps", "ppsx", "odp", "csv", "tsv", "rtf", "odt") -> "doc"
                    ext == "apk" -> "apk"
                    else -> "file"
                }

                val kind = when (type) {
                    "folder" -> "folder"
                    "image", "video", "audio" -> "media"
                    "archive" -> "archive"
                    "doc" -> "doc"
                    else -> "file"
                }
                
                val sizeStr = if (isFolder) {
                    "--"
                } else {
                    file.getSize()?.toLong()?.let { formatSize(it) } ?: "Unknown"
                }
                
                val changedStr = file.modifiedTime?.value?.let { dateFormat.format(Date(it)) } ?: "Unknown"
                
                items.add(
                    FileItem(
                        id = idCounter++,
                        path = "drive_id:${file.id}",
                        name = name,
                        type = type,
                        kind = kind,
                        size = sizeStr,
                        changed = changedStr,
                        owner = file.owners?.firstOrNull()?.displayName ?: "Me",
                        isPinned = pinned.contains("drive_id:${file.id}"),
                        isLocked = locked.contains("drive_id:${file.id}"),
                        isEmptyFolder = isFolder,
                        sizeBytes = file.getSize()?.toLong() ?: 0L,
                        lastModified = file.modifiedTime?.value ?: 0L,
                        thumbnailLink = file.thumbnailLink
                    )
                )
            }
            return@withContext items
    }



    suspend fun deleteDriveFile(fileId: String): String? = withContext(Dispatchers.IO) {
        if (driveService == null) return@withContext "Drive service not initialized"
        try {
            val file = com.google.api.services.drive.model.File().setTrashed(true)
            driveService!!.files().update(fileId, file).setSupportsAllDrives(true).execute()
            null
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                driveService!!.files().delete(fileId).setSupportsAllDrives(true).execute()
                null
            } catch (e2: Exception) {
                e2.printStackTrace()
                e2.message ?: "Unknown error"
            }
        }
    }

    // Added for FileSource/dual-pane support: pulls the download/upload
    // logic that already existed inside copyFiles() into standalone,
    // reusable methods so DriveFileSource can call them directly.
    suspend fun downloadDriveFileToLocal(fileId: String, destination: File): Result<File> = withContext(Dispatchers.IO) {
        if (driveService == null) return@withContext Result.failure(IllegalStateException("Drive not connected"))
        try {
            val driveFile = driveService!!.files().get(fileId)
                .setSupportsAllDrives(true)
                .setFields("name, size, mimeType")
                .execute()
            val isGoogleDoc = driveFile.mimeType?.startsWith("application/vnd.google-apps.") == true
            val size = driveFile.size ?: 0L

            if (size == 0L || isGoogleDoc) {
                destination.createNewFile()
            } else {
                java.io.FileOutputStream(destination).use { out ->
                    driveService!!.files().get(fileId).setSupportsAllDrives(true).executeMediaAndDownloadTo(out)
                }
            }
            Result.success(destination)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadLocalFileToDrive(localFile: File, destParentLocation: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (driveService == null) return@withContext Result.failure(IllegalStateException("Drive not connected"))
        try {
            val destParentId = if (destParentLocation == "drive") "root" else destParentLocation.removePrefix("drive_id:")
            val fileContent = com.google.api.client.http.FileContent("application/octet-stream", localFile)
            val driveFile = com.google.api.services.drive.model.File()
            driveFile.name = localFile.name
            driveFile.parents = listOf(destParentId)
            driveService!!.files().create(driveFile, fileContent).execute()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getDriveStorageQuota(): Pair<Long, Long>? = withContext(Dispatchers.IO) {
        if (driveService == null) return@withContext null
        try {
            val about = driveService!!.about().get().setFields("storageQuota").execute()
            val quota = about.storageQuota
            val limit = quota.limit ?: 0L
            val usage = quota.usage ?: 0L
            return@withContext Pair(usage, limit)
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext null
        }
    }

    suspend fun downloadDriveFile(fileId: String, fileName: String): File? = withContext(Dispatchers.IO) {
        if (driveService == null) return@withContext null
        try {
            val cacheDir = File(context.cacheDir, "drive_cache")
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            val outputFile = File(cacheDir, fileName)
            
            // First check if the file is 0 bytes or a google docs file (which has no media)
            val driveFile = driveService!!.files().get(fileId).setFields("size, mimeType").execute()
            val size = driveFile.size ?: 0L
            
            if (size == 0L || driveFile.mimeType?.startsWith("application/vnd.google-apps.") == true) {
                // For empty files or google native docs without exports, just create an empty local file
                outputFile.createNewFile()
                return@withContext outputFile
            }

            val outputStream = java.io.FileOutputStream(outputFile)
            driveService!!.files().get(fileId).executeMediaAndDownloadTo(outputStream)
            outputStream.close()
            return@withContext outputFile
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext null
        }
    }

    @Volatile
    private var lastScannedVolumeRoots: Set<String> = emptySet()

    private fun canonicalPathKey(path: String): String {
        // Pure string normalization to avoid slow realpath()/stat() syscalls per row on Android FUSE storage
        var p = path.trim()
        if (p.isEmpty()) return "/"
        if (p.startsWith("/sdcard/")) {
            p = "/storage/emulated/0/" + p.removePrefix("/sdcard/")
        } else if (p == "/sdcard") {
            p = "/storage/emulated/0"
        }
        if (p.contains("//")) {
            p = p.replace(Regex("/+"), "/")
        }
        return p.trimEnd('/').ifEmpty { "/" }
    }

    suspend fun scanDeviceForCleaner(): CleanerData = withContext(Dispatchers.IO) {
        val mountedRoots = com.filo.filemanager.data.StorageUtils.getAllMountedStorageRoots(context).ifEmpty {
            listOf(
                com.filo.filemanager.data.StorageVolumeInfo(
                    path = Environment.getExternalStorageDirectory().absolutePath,
                    label = "Internal storage",
                    isPrimary = true,
                    isRemovable = false
                )
            )
        }
        lastScannedVolumeRoots = mountedRoots.map { canonicalPathKey(it.path) }.toSet()

        val docFiles = mutableListOf<FileItem>()
        val imgFiles = mutableListOf<FileItem>()
        val vidFiles = mutableListOf<FileItem>()
        val audioFiles = mutableListOf<FileItem>()
        val appFiles = mutableListOf<FileItem>()
        val archiveFiles = mutableListOf<FileItem>()
        val largeFiles = mutableListOf<FileItem>()
        val emptyFolderFiles = mutableListOf<FileItem>()
        val allFilesBySize = mutableMapOf<Long, MutableList<FileItem>>()

        var docsSize = 0L
        var imgSize = 0L
        var vidSize = 0L
        var audioSize = 0L
        var appSize = 0L
        var archiveSize = 0L
        var largeFilesSize = 0L

        val docExts = setOf("pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ppt", "pptx", "pptm", "pps", "ppsx", "csv", "tsv", "xml", "html", "htm", "md", "log", "yaml", "yml", "rtf", "odt", "ods", "odp", "epub", "ini", "conf", "properties", "toml")
        val imgExts = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg")
        val vidExts = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "ts", "m4v")
        val audioExts = setOf("mp3", "wav", "flac", "ogg", "m4a", "aac", "opus", "wma", "amr")
        val appExts = setOf("apk", "apks", "xapk", "apkm", "aab")
        val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")

        val pinned = getPinnedFiles()
        val locked = getLockedFiles()
        val sharedDateFormat = getShortDateFormat()
        val seenFileKeys = HashSet<String>(1024)
        val seenEmptyDirKeys = HashSet<String>(256)
        var idCounter = 100000
        var processedCount = 0

        for (volume in mountedRoots) {
            if (!isActive) break
            val rootDir = File(volume.path)
            if (!rootDir.exists() || !rootDir.isDirectory || !rootDir.canRead()) continue
            try {
                rootDir.walkTopDown().onEnter { dir ->
                    val path = dir.absolutePath
                    val name = dir.name
                    !path.contains("/Android/data") &&
                    !path.contains("/Android/obb") &&
                    !name.startsWith(".filo_trash") &&
                    !path.contains("/.filo_trash") &&
                    !name.startsWith(".filo_vault") &&
                    !path.contains("/.filo_vault") &&
                    (!name.startsWith(".") || dir == rootDir)
                }.forEach { file ->
                    if (!isActive) return@forEach
                    val name = file.name
                    if (name.startsWith(".")) return@forEach
                    val fullPath = file.absolutePath
                    if (fullPath.contains("/.filo_trash") || fullPath.contains("/.filo_vault")) return@forEach
                    processedCount++
                    if (processedCount % 128 == 0) {
                        yield()
                    }

                    val key = canonicalPathKey(fullPath)
                    if (file.isDirectory) {
                        val isDirEmpty = try {
                            java.nio.file.Files.newDirectoryStream(file.toPath()).use { !it.iterator().hasNext() }
                        } catch (_: Exception) {
                            file.list()?.isEmpty() == true
                        }
                        if (isDirEmpty && seenEmptyDirKeys.add(key)) {
                            val modified = file.lastModified()
                            emptyFolderFiles.add(
                                FileItem(
                                    id = idCounter++,
                                    path = fullPath,
                                    name = name,
                                    type = "folder",
                                    kind = "folder",
                                    size = "--",
                                    changed = sharedDateFormat.format(Date(modified)),
                                    owner = "Me",
                                    isPinned = pinned.contains(fullPath),
                                    isLocked = locked.contains(fullPath),
                                    isEmptyFolder = true,
                                    sizeBytes = 0L,
                                    lastModified = modified
                                )
                            )
                        }
                    } else {
                        if (!seenFileKeys.add(key)) return@forEach
                        val size = file.length()
                        val dotIdx = name.lastIndexOf('.')
                        val ext = if (dotIdx > 0 && dotIdx < name.length - 1) name.substring(dotIdx + 1).lowercase(Locale.getDefault()) else ""
                        val modified = file.lastModified()
                        val changedStr = sharedDateFormat.format(Date(modified))

                        val typeStr = when (ext) {
                            in imgExts -> "image"
                            in vidExts -> "video"
                            in audioExts -> "audio"
                            in archiveExts -> "archive"
                            in docExts -> "doc"
                            in appExts -> "apk"
                            else -> "file"
                        }
                        val item = FileItem(
                            id = idCounter++,
                            path = fullPath,
                            name = name,
                            type = typeStr,
                            kind = "file",
                            size = formatSize(size),
                            changed = changedStr,
                            owner = "Me",
                            isPinned = pinned.contains(fullPath),
                            isLocked = locked.contains(fullPath),
                            isEmptyFolder = false,
                            sizeBytes = size,
                            lastModified = modified,
                            duration = null
                        )

                        when (ext) {
                            in docExts -> { docFiles.add(item); docsSize += size }
                            in imgExts -> { imgFiles.add(item); imgSize += size }
                            in vidExts -> { vidFiles.add(item); vidSize += size }
                            in audioExts -> { audioFiles.add(item); audioSize += size }
                            in appExts -> { appFiles.add(item); appSize += size }
                            in archiveExts -> { archiveFiles.add(item); archiveSize += size }
                        }

                        if (size >= 50L * 1024L * 1024L) {
                            largeFiles.add(item)
                            largeFilesSize += size
                        }

                        if (size > 1024L) {
                            allFilesBySize.getOrPut(size) { mutableListOf() }.add(item)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // Supplement with MediaStore across all external volumes (catches any indexed media missed by traversal)
        try {
            val volumeNames = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                try {
                    android.provider.MediaStore.getExternalVolumeNames(context)
                } catch (_: Exception) {
                    setOf("external")
                }
            } else {
                setOf("external")
            }
            val projection = arrayOf(
                android.provider.MediaStore.MediaColumns.DATA,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.SIZE,
                android.provider.MediaStore.MediaColumns.DATE_MODIFIED
            )
            for (volName in volumeNames) {
                if (!isActive) break
                for (mediaUri in listOf(
                    android.provider.MediaStore.Audio.Media.getContentUri(volName),
                    android.provider.MediaStore.Video.Media.getContentUri(volName),
                    android.provider.MediaStore.Images.Media.getContentUri(volName)
                )) {
                    try {
                        context.contentResolver.query(mediaUri, projection, null, null, null)?.use { cursor ->
                            val dataCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                            val nameCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
                            val sizeCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.SIZE)
                            val modCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATE_MODIFIED)
                            while (cursor.moveToNext()) {
                                val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                                if (path.isNullOrEmpty() || path.contains("/.") || path.contains("/Android/data") || path.contains("/Android/obb") || path.contains("/.filo_trash") || path.contains("/.filo_vault")) continue
                                val f = File(path)
                                if (!f.exists() || !f.isFile) continue
                                val key = canonicalPathKey(path)
                                if (!seenFileKeys.add(key)) continue
                                val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: f.name
                                if (name.startsWith(".")) continue
                                val size = (if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L).takeIf { it > 0L } ?: f.length()
                                val lastMod = (if (modCol >= 0) cursor.getLong(modCol) * 1000L else 0L).takeIf { it > 0L } ?: f.lastModified()
                                val item = buildFileItemFast(
                                    id = idCounter++,
                                    fullPath = path,
                                    name = name,
                                    isFolder = false,
                                    sizeBytes = size,
                                    lastModified = lastMod,
                                    pinned = pinned,
                                    locked = locked,
                                    dateFormat = sharedDateFormat
                                )
                                when (item.type) {
                                    "image" -> { imgFiles.add(item); imgSize += size }
                                    "video" -> { vidFiles.add(item); vidSize += size }
                                    "audio" -> { audioFiles.add(item); audioSize += size }
                                }
                                if (size >= 50L * 1024L * 1024L) {
                                    largeFiles.add(item)
                                    largeFilesSize += size
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}

        // Scan Download / Downloads directories across ALL mounted storage volumes
        val downloadDirs = LinkedHashMap<String, File>()
        try {
            val primaryDl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (primaryDl.exists() && primaryDl.isDirectory) {
                downloadDirs[canonicalPathKey(primaryDl.absolutePath)] = primaryDl
            }
        } catch (_: Exception) {}
        for (vol in mountedRoots) {
            val root = File(vol.path)
            for (subName in listOf("Download", "Downloads")) {
                val cand = File(root, subName)
                if (cand.exists() && cand.isDirectory && cand.canRead()) {
                    downloadDirs.putIfAbsent(canonicalPathKey(cand.absolutePath), cand)
                }
            }
        }
        val seenDownloadKeys = HashSet<String>()
        val downloadFilesList = mutableListOf<File>()
        for (dir in downloadDirs.values) {
            try {
                dir.listFiles()?.forEach { f ->
                    if (!f.name.startsWith(".")) {
                        val key = canonicalPathKey(f.absolutePath)
                        if (seenDownloadKeys.add(key)) {
                            downloadFilesList.add(f)
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        val downloadsCount = downloadFilesList.size
        val downloadsSize = downloadFilesList.sumOf { if (it.isFile) it.length() else 0L }
        val downloadFiles = downloadFilesList.map { f ->
            val size = if (f.isFile) f.length() else 0L
            val modified = f.lastModified()
            val isDir = f.isDirectory
            val ext = f.extension.lowercase(Locale.getDefault())
            val typeStr = when (ext) {
                in imgExts -> "image"
                in vidExts -> "video"
                in audioExts -> "audio"
                in archiveExts -> "archive"
                in docExts -> "doc"
                in appExts -> "apk"
                else -> "file"
            }
            FileItem(
                id = idCounter++,
                path = f.absolutePath,
                name = f.name,
                type = if (isDir) "folder" else typeStr,
                kind = if (isDir) "folder" else "file",
                size = if (isDir) "--" else formatSize(size),
                changed = sharedDateFormat.format(Date(modified)),
                owner = "Me",
                isPinned = pinned.contains(f.absolutePath),
                isLocked = locked.contains(f.absolutePath),
                isEmptyFolder = false,
                sizeBytes = size,
                lastModified = modified
            )
        }.sortedByDescending { it.lastModified }

        val stat = android.os.StatFs(Environment.getDataDirectory().absolutePath)
        val totalStorageBytes = stat.totalBytes
        val freeStorageBytes = stat.availableBytes
        val usedStorageBytes = totalStorageBytes - freeStorageBytes

        // Calculate other bytes by subtracting known categories from the actual used space
        val knownScannedBytes = docsSize + imgSize + vidSize + audioSize + appSize + archiveSize
        val otherBytes = java.lang.Math.max(0L, usedStorageBytes - knownScannedBytes)
        
        // Find duplicates
        val duplicateFiles = mutableListOf<FileItem>()
        var duplicateSize = 0L
        for ((size, files) in allFilesBySize) {
            if (files.size > 1) {
                // Potential duplicates based on size. Compute full file hash.
                val filesByHash = mutableMapOf<String, MutableList<FileItem>>()
                for (fileItem in files) {
                    try {
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        val file = java.io.File(fileItem.path)
                        file.inputStream().use { input ->
                            val buffer = ByteArray(8192)
                            var read: Int
                            var totalRead = 0
                            while (input.read(buffer).also { read = it } != -1) {
                                digest.update(buffer, 0, read)
                                totalRead += read
                                if (totalRead >= 16384) break // Hash only first 16KB for extreme speedup
                            }
                        }
                        val hash = digest.digest().joinToString("") { "%02x".format(it) }
                        filesByHash.getOrPut(hash) { mutableListOf() }.add(fileItem)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                
                // Add exact duplicates to the list (excluding the original)
                for ((_, hashFiles) in filesByHash) {
                    if (hashFiles.size > 1) {
                        // Function to check if a file can be deleted
                        fun canDelete(path: String): Boolean {
                            if (File(path).canWrite()) return true
                            if (hasShizuku() && (path.contains("Android/data") || path.contains("Android/obb"))) return true
                            return false
                        }

                        // Sort by deleteability (false first, so undeletable becomes original) and then by modified time
                        val sorted = hashFiles.sortedWith(compareBy({ canDelete(it.path) }, { it.lastModified }))
                        
                        // Keep the rest as extras, but only if they are actually deletable
                        val extras = sorted.drop(1).filter { canDelete(it.path) }
                        if (extras.isNotEmpty()) {
                            duplicateFiles.addAll(extras)
                            duplicateSize += size * extras.size
                        }
                    }
                }
            }
        }
        
        return@withContext CleanerData(
            documents = CleanerCategoryData("Documents", docFiles.sortedByDescending { it.sizeBytes }.toImmutableList(), docsSize),
            images = CleanerCategoryData("Images", imgFiles.sortedByDescending { it.sizeBytes }.toImmutableList(), imgSize),
            videos = CleanerCategoryData("Videos", vidFiles.sortedByDescending { it.sizeBytes }.toImmutableList(), vidSize),
            audio = CleanerCategoryData("Audio", audioFiles.sortedByDescending { it.sizeBytes }.toImmutableList(), audioSize),
            apps = CleanerCategoryData("APKs", appFiles.sortedByDescending { it.sizeBytes }.toImmutableList(), appSize),
            emptyFolders = CleanerCategoryData("Empty folders", emptyFolderFiles.toImmutableList(), 0L),
            duplicates = CleanerCategoryData("Duplicates", duplicateFiles.sortedByDescending { it.sizeBytes }.toImmutableList(), duplicateSize),
            otherBytes = otherBytes,
            totalStorageBytes = totalStorageBytes,
            freeStorageBytes = freeStorageBytes,
            archives = CleanerCategoryData("Archives", archiveFiles.sortedByDescending { it.sizeBytes }.toImmutableList(), archiveSize),
            downloadsCount = downloadsCount,
            downloadsSizeBytes = downloadsSize,
            largeFilesSizeBytes = largeFilesSize,
            downloads = CleanerCategoryData("Downloads", downloadFiles.toImmutableList(), downloadsSize),
            large = CleanerCategoryData("Large", largeFiles.sortedByDescending { it.sizeBytes }.toImmutableList(), largeFilesSize)
        )
    }

    val trashDir = File(Environment.getExternalStorageDirectory(), ".filo_trash")

suspend fun moveToTrash(paths: List<String>) = withContext(Dispatchers.IO) {
        invalidateCategoryCache()
        if (!trashDir.exists()) trashDir.mkdirs()
        
        val noMedia = File(trashDir, ".nomedia")
        if (!noMedia.exists()) noMedia.createNewFile()

        val registryFile = File(trashDir, "trash_registry.json")
        val registry = if (registryFile.exists()) {
            JSONArray(registryFile.readText())
        } else {
            JSONArray()
        }

        paths.forEach { path ->
            try {
                val sourceFile = File(path)
                val encodedName = android.util.Base64.encodeToString(path.toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
                val destFile = File(trashDir, encodedName)
                
                var success = false
                val isRestricted = path.contains("Android/data") || path.contains("Android/obb")
                
                  if (isRestricted && hasShizuku()) {
                      success = runShizukuCommand("cp -r \"$path\" \"${destFile.absolutePath}\"")
                      if (success) runShizukuCommand("rm -rf \"$path\"")
                  } else {
                    if (sourceFile.exists()) {
                        success = sourceFile.renameTo(destFile) || (sourceFile.copyRecursively(destFile, overwrite = true) && sourceFile.deleteRecursively())
                        if (!success && destFile.exists() && sourceFile.exists()) {
                            // If copied to trash but source couldn't be deleted by File API, try fallbacks
                            try {
                                val uri = android.provider.MediaStore.Files.getContentUri("external")
                                context.contentResolver.delete(uri, "${android.provider.MediaStore.MediaColumns.DATA} = ?", arrayOf(path))
                            } catch (e: Exception) {}
                            if (hasShizuku() && sourceFile.exists()) {
                                runShizukuCommand("rm -rf \"$path\"")
                            }
                            success = !sourceFile.exists()
                            if (!success && destFile.exists()) {
                                destFile.deleteRecursively()
                            }
                        }
                    }
                }

                if (success) {
                    try {
                        val uri = android.provider.MediaStore.Files.getContentUri("external")
                        context.contentResolver.delete(uri, "${android.provider.MediaStore.MediaColumns.DATA} = ?", arrayOf(path))
                    } catch (e: Exception) {}
                    for (j in registry.length() - 1 downTo 0) {
                        val existing = registry.optJSONObject(j)
                        if (existing?.optString("encodedName") == encodedName) {
                            registry.remove(j)
                        }
                    }
                    val entry = JSONObject().apply {
                        put("encodedName", encodedName)
                        put("originalPath", path)
                        put("deletedAt", System.currentTimeMillis())
                        put("originalName", sourceFile.name)
                        put("isDirectory", sourceFile.isDirectory)
                    }
                    registry.put(entry)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        
        registryFile.writeText(registry.toString())
        try {
            android.media.MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
        } catch (e: Exception) {}
    }

    suspend fun restoreFromTrash(encodedNames: List<String>) = withContext(Dispatchers.IO) {
        if (!trashDir.exists()) return@withContext
        val registryFile = File(trashDir, "trash_registry.json")
        if (!registryFile.exists()) return@withContext

        val registry = JSONArray(registryFile.readText())
        val newRegistry = JSONArray()
        val restoredPaths = mutableListOf<String>()

        for (i in 0 until registry.length()) {
            val entry = registry.getJSONObject(i)
            val encName = entry.getString("encodedName")
            if (encodedNames.contains(encName)) {
                val originalPath = entry.getString("originalPath")
                val originalName = entry.optString("originalName")
                val trashFile = File(trashDir, encName)
                if (trashFile.exists()) {
                    val intendedDest = File(originalPath)
                    val parentDir = intendedDest.parentFile ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    if (!parentDir.exists()) parentDir.mkdirs()

                    val destFile = if (intendedDest.exists()) {
                        val existingNames = parentDir.list()?.toSet() ?: emptySet()
                        File(parentDir, suggestNonConflictingName(originalName.ifBlank { intendedDest.name }, existingNames))
                    } else {
                        intendedDest
                    }

                    var restored = trashFile.renameTo(destFile)
                    if (!restored) {
                        restored = copyFileOrFolderBuffered(trashFile, destFile)
                        if (restored && destFile.exists()) {
                            trashFile.deleteRecursively()
                        } else {
                            destFile.deleteRecursively()
                            restored = false
                        }
                    }

                    if (restored && destFile.exists()) {
                        restoredPaths.add(destFile.absolutePath)
                    } else {
                        newRegistry.put(entry)
                    }
                }
            } else {
                newRegistry.put(entry)
            }
        }
        registryFile.writeText(newRegistry.toString())
        if (restoredPaths.isNotEmpty()) {
            try {
                android.media.MediaScannerConnection.scanFile(context, restoredPaths.toTypedArray(), null, null)
            } catch (_: Exception) {}
        }
    }

    suspend fun permanentlyDeleteTrash(encodedNames: List<String>) = withContext(Dispatchers.IO) {
        if (!trashDir.exists()) return@withContext
        val registryFile = File(trashDir, "trash_registry.json")
        if (!registryFile.exists()) return@withContext
        
        val registry = JSONArray(registryFile.readText())
        val newRegistry = JSONArray()
        
        for (i in 0 until registry.length()) {
            val entry = registry.getJSONObject(i)
            val encName = entry.getString("encodedName")
            if (encodedNames.contains(encName)) {
                val trashFile = File(trashDir, encName)
                if (trashFile.exists()) {
                    trashFile.deleteRecursively()
                }
            } else {
                newRegistry.put(entry)
            }
        }
        registryFile.writeText(newRegistry.toString())
    }

    suspend fun getTrashFiles(expiryTimeMs: Long = 7L * 24 * 60 * 60 * 1000L): List<FileItem> = withContext(Dispatchers.IO) {
        val trashFiles = mutableListOf<FileItem>()
        if (!trashDir.exists()) return@withContext emptyList()
        
        val registryFile = File(trashDir, "trash_registry.json")
        if (!registryFile.exists()) return@withContext emptyList()
        
        val registry = JSONArray(registryFile.readText())
        val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
        val currentTime = System.currentTimeMillis()
        
        val newRegistry = JSONArray()
        val seenEncodedNames = mutableSetOf<String>()
        val usedIds = mutableSetOf<Int>()
        
        for (i in 0 until registry.length()) {
            val entry = registry.getJSONObject(i)
            val encName = entry.getString("encodedName")
            if (!seenEncodedNames.add(encName)) {
                continue
            }

            val deletedAt = entry.getLong("deletedAt")
            val originalName = entry.getString("originalName")
            val isDirectory = entry.getBoolean("isDirectory")
            val originalPath = entry.getString("originalPath")
            
            val trashFile = File(trashDir, encName)
            if (trashFile.exists()) {
                if (currentTime - deletedAt > expiryTimeMs) {
                    trashFile.deleteRecursively()
                } else {
                    newRegistry.put(entry)
                    val daysLeft = ((expiryTimeMs - (currentTime - deletedAt)) / (1000 * 60 * 60 * 24)).toInt()
                    val ext = if (isDirectory) "" else originalName.substringAfterLast(".", "")
                    val type = if (isDirectory) {
                        "folder"
                    } else {
                        when {
                            ext in listOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg") -> "image"
                            ext in listOf("mp4", "mkv", "avi", "mov", "webm") -> "video"
                            ext in listOf("mp3", "wav", "ogg", "flac", "m4a") -> "audio"
                            ext in listOf("zip", "rar", "7z", "tar", "gz") -> "archive"
                            ext in listOf("pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ods", "ppt", "pptx", "pptm", "pps", "ppsx", "odp", "csv", "tsv", "rtf", "odt") -> "doc"
                            ext == "apk" -> "apk"
                            else -> "file"
                        }
                    }
                    
                    val sizeStr = if (isDirectory) "" else formatSize(trashFile.length())
                    val changedStr = dateFormat.format(Date(deletedAt))
                    
                    var uniqueId = encName.hashCode()
                    while (usedIds.contains(uniqueId)) {
                        uniqueId++
                    }
                    usedIds.add(uniqueId)
                    
                    trashFiles.add(
                        FileItem(
                            id = uniqueId,
                            path = trashFile.absolutePath,
                            name = originalName,
                            type = type,
                            kind = type,
                            size = sizeStr,
                            changed = changedStr,
                            owner = "me",
                            isPinned = false,
                            isEmptyFolder = isDirectory && trashFile.list()?.isEmpty() == true,
                            sizeBytes = trashFile.length(),
                            lastModified = deletedAt,
                            originalPath = originalPath,
                            encodedTrashName = encName
                        )
                    )
                }
            }
        }
        
        if (newRegistry.length() != registry.length()) {
            registryFile.writeText(newRegistry.toString())
        }
        
        return@withContext trashFiles
    }

    private fun queryMediaStoreCategory(categoryKey: String): List<FileItem> {
        val key = categoryKey.lowercase(Locale.getDefault())
        val docExts = setOf("pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ppt", "pptx", "pptm", "pps", "ppsx", "csv", "tsv", "xml", "html", "htm", "md", "log", "yaml", "yml", "rtf", "odt", "ods", "odp", "epub", "cbz", "cbr", "ini", "conf", "properties", "toml")
        val imgExts = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg")
        val vidExts = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "ts", "m4v")
        val audioExts = setOf("mp3", "wav", "flac", "ogg", "m4a", "aac", "opus", "wma", "amr")
        val appExts = setOf("apk", "apks", "xapk", "apkm", "aab")
        val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz")

        val pinned = getPinnedFiles()
        val locked = getLockedFiles()
        val dateFormat = getShortDateFormat()
        val results = ArrayList<FileItem>(512)
        val seenKeys = HashSet<String>(1024)
        var idCounter = 400000

        val mountedRoots = com.filo.filemanager.data.StorageUtils.getAllMountedStorageRoots(context)

        // Special case: Downloads across all mounted storage volumes (Internal + SD Card + OTG)
        if (key == "download" || key == "downloads") {
            val downloadDirs = LinkedHashMap<String, File>()
            try {
                val primaryDl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (primaryDl.exists() && primaryDl.isDirectory) {
                    downloadDirs[canonicalPathKey(primaryDl.absolutePath)] = primaryDl
                }
            } catch (_: Exception) {}
            for (vol in mountedRoots) {
                val root = File(vol.path)
                for (subName in listOf("Download", "Downloads")) {
                    val cand = File(root, subName)
                    if (cand.exists() && cand.isDirectory && cand.canRead()) {
                        downloadDirs.putIfAbsent(canonicalPathKey(cand.absolutePath), cand)
                    }
                }
            }
            for (dir in downloadDirs.values) {
                try {
                    dir.listFiles()?.forEach { f ->
                        if (!f.name.startsWith(".")) {
                            val k = canonicalPathKey(f.absolutePath)
                            if (seenKeys.add(k)) {
                                results.add(
                                    buildFileItemFast(
                                        id = idCounter++,
                                        fullPath = f.absolutePath,
                                        name = f.name,
                                        isFolder = f.isDirectory,
                                        sizeBytes = if (f.isFile) f.length() else 0L,
                                        lastModified = f.lastModified(),
                                        pinned = pinned,
                                        locked = locked,
                                        dateFormat = dateFormat
                                    )
                                )
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
            return results.sortedByDescending { it.lastModified }
        }

        val volumeNames = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            try {
                android.provider.MediaStore.getExternalVolumeNames(context).ifEmpty { setOf("external") }
            } catch (_: Exception) {
                setOf("external")
            }
        } else {
            setOf("external")
        }

        // Push extension/size/directory filtering down to SQLite inside MediaStore to cut IPC rows by 10x-20x
        val dataColName = android.provider.MediaStore.MediaColumns.DATA
        val sizeColName = android.provider.MediaStore.MediaColumns.SIZE
        val isTypedMedia = key in setOf("image", "images", "video", "videos", "audio", "music")
        val (selection, selectionArgs) = when (key) {
            "large", "largefiles", "large files", "other files", "other" ->
                ("$sizeColName >= ? AND $dataColName NOT LIKE '%/.%' AND $dataColName NOT LIKE '%/Android/data/%' AND $dataColName NOT LIKE '%/Android/obb/%'") to
                    arrayOf((50L * 1024L * 1024L).toString())
            "doc", "docs", "documents" -> {
                val clause = docExts.joinToString(" OR ") { "$dataColName LIKE ?" }
                ("($clause) AND $sizeColName >= 0 AND $dataColName NOT LIKE '%/.%' AND $dataColName NOT LIKE '%/Android/data/%' AND $dataColName NOT LIKE '%/Android/obb/%'") to
                    docExts.map { "%.$it" }.toTypedArray()
            }
            "apk", "apks", "app", "apps" -> {
                val clause = appExts.joinToString(" OR ") { "$dataColName LIKE ?" }
                ("($clause) AND $dataColName NOT LIKE '%/.%' AND $dataColName NOT LIKE '%/Android/data/%' AND $dataColName NOT LIKE '%/Android/obb/%'") to
                    appExts.map { "%.$it" }.toTypedArray()
            }
            "archive", "archives" -> {
                val clause = archiveExts.joinToString(" OR ") { "$dataColName LIKE ?" }
                ("($clause) AND $dataColName NOT LIKE '%/.%' AND $dataColName NOT LIKE '%/Android/data/%' AND $dataColName NOT LIKE '%/Android/obb/%'") to
                    archiveExts.map { "%.$it" }.toTypedArray()
            }
            else -> ("$dataColName NOT LIKE '%/.%' AND $dataColName NOT LIKE '%/Android/data/%' AND $dataColName NOT LIKE '%/Android/obb/%'") to null
        }

        val projection = arrayOf(
            android.provider.MediaStore.MediaColumns.DATA,
            android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
            android.provider.MediaStore.MediaColumns.SIZE,
            android.provider.MediaStore.MediaColumns.DATE_MODIFIED
        )

        for (volumeName in volumeNames) {
            val uri = when (key) {
                "image", "images" -> android.provider.MediaStore.Images.Media.getContentUri(volumeName)
                "video", "videos" -> android.provider.MediaStore.Video.Media.getContentUri(volumeName)
                "audio", "music" -> android.provider.MediaStore.Audio.Media.getContentUri(volumeName)
                else -> android.provider.MediaStore.Files.getContentUri(volumeName)
            }

            try {
                context.contentResolver.query(
                    uri,
                    projection,
                    selection,
                    selectionArgs,
                    "${android.provider.MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val dataCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                    val nameCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.SIZE)
                    val modCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATE_MODIFIED)

                    while (cursor.moveToNext()) {
                        val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                        if (path.isNullOrEmpty() || path.contains("/.filo_trash") || path.contains("/.filo_vault")) continue
                        val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: path.substringAfterLast('/')
                        if (name.isEmpty() || name.startsWith(".")) continue

                        if (!isTypedMedia) {
                            val ext = fastLowerExtension(name, false)
                            val matches = when (key) {
                                "doc", "docs", "documents" -> ext in docExts
                                "apk", "apks", "app", "apps" -> ext in appExts
                                "archive", "archives" -> ext in archiveExts
                                "large", "largefiles", "large files", "other files", "other" -> ext.isNotEmpty()
                                else -> false
                            }
                            if (!matches) continue
                        }

                        val cKey = canonicalPathKey(path)
                        if (!seenKeys.add(cKey)) continue

                        val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                        val lastMod = if (modCol >= 0) cursor.getLong(modCol) * 1000L else 0L

                        results.add(
                            buildFileItemFast(
                                id = idCounter++,
                                fullPath = path,
                                name = name,
                                isFolder = false,
                                sizeBytes = sizeBytes,
                                lastModified = lastMod,
                                pinned = pinned,
                                locked = locked,
                                dateFormat = dateFormat
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // Supplement with direct filesystem walk on removable/SD/OTG roots only (and primary audio dirs only if MediaStore returned nothing)
        val rootsToWalk = buildList {
            for (vol in mountedRoots) {
                if (!vol.isPrimary) {
                    add(File(vol.path))
                } else if ((key == "audio" || key == "music") && results.isEmpty()) {
                    val primary = File(vol.path)
                    for (sub in listOf("Music", "Recordings", "Audiobooks", "Podcasts", "Ringtones", "Notifications", "Alarms", "Download", "Downloads")) {
                        val cand = File(primary, sub)
                        if (cand.exists() && cand.isDirectory && cand.canRead()) add(cand)
                    }
                }
            }
        }
        for (walkRoot in rootsToWalk) {
            if (!walkRoot.exists() || !walkRoot.isDirectory || !walkRoot.canRead()) continue
            try {
                walkRoot.walkTopDown().onEnter { dir ->
                    val path = dir.absolutePath
                    val name = dir.name
                    !path.contains("/Android/data") &&
                    !path.contains("/Android/obb") &&
                    !name.startsWith(".filo_trash") &&
                    !path.contains("/.filo_trash") &&
                    !name.startsWith(".filo_vault") &&
                    !path.contains("/.filo_vault") &&
                    (!name.startsWith(".") || dir == walkRoot)
                }.forEach { file ->
                    if (!file.isFile) return@forEach
                    val name = file.name
                    if (name.startsWith(".")) return@forEach
                    val fullPath = file.absolutePath
                    if (fullPath.contains("/.filo_trash") || fullPath.contains("/.filo_vault")) return@forEach

                    val dotIdx = name.lastIndexOf('.')
                    val ext = if (dotIdx > 0 && dotIdx < name.length - 1) name.substring(dotIdx + 1).lowercase(Locale.getDefault()) else ""
                    val sizeBytes = file.length()
                    val matches = when (key) {
                        "image", "images" -> ext in imgExts
                        "video", "videos" -> ext in vidExts
                        "audio", "music" -> ext in audioExts
                        "doc", "docs", "documents" -> ext in docExts
                        "apk", "apks", "app", "apps" -> ext in appExts
                        "archive", "archives" -> ext in archiveExts
                        "large", "largefiles", "large files", "other files", "other" -> sizeBytes >= 50L * 1024L * 1024L
                        else -> false
                    }
                    if (!matches) return@forEach
                    val cKey = canonicalPathKey(fullPath)
                    if (!seenKeys.add(cKey)) return@forEach
                    results.add(
                        buildFileItemFast(
                            id = idCounter++,
                            fullPath = fullPath,
                            name = name,
                            isFolder = false,
                            sizeBytes = sizeBytes,
                            lastModified = file.lastModified(),
                            pinned = pinned,
                            locked = locked,
                            dateFormat = dateFormat
                        )
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return results
    }

    suspend fun getCategoryFiles(
        categoryKey: String,
        cleanerData: CleanerData?,
        forceRefresh: Boolean = false
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val key = categoryKey.lowercase(Locale.getDefault())
        val currentMountedRoots = com.filo.filemanager.data.StorageUtils.getAllMountedStorageRoots(context)
            .map { canonicalPathKey(it.path) }
            .toSet()

        val cached = if (!forceRefresh && cleanerData != null && currentMountedRoots == lastScannedVolumeRoots) {
            when (key) {
                "image", "images" -> cleanerData.images.files
                "video", "videos" -> cleanerData.videos.files
                "audio", "music" -> cleanerData.audio.files
                "doc", "docs", "documents" -> cleanerData.documents.files
                "apk", "apks", "app", "apps" -> cleanerData.apps.files
                "archive", "archives" -> cleanerData.archives.files
                "download", "downloads" -> cleanerData.downloads.files
                "large", "largefiles", "large files", "other files", "other" -> cleanerData.large.files
                "duplicates", "duplicate" -> cleanerData.duplicates.files
                "empty folders", "empty_folders" -> cleanerData.emptyFolders.files
                else -> null
            }
        } else {
            null
        }
        if (cached != null) {
            return@withContext cached
        }

        // Fast TTL in-memory cache so reopening Images/Docs/Videos/etc. is instantaneous
        val memCached = categoryMemoryCache[key]
        val nowMs = System.currentTimeMillis()
        if (!forceRefresh && memCached != null &&
            memCached.volumeRoots == currentMountedRoots &&
            (nowMs - memCached.timestampMs) < categoryCacheTtlMs
        ) {
            return@withContext memCached.items
        }

        if (key in setOf("image", "images", "video", "videos", "audio", "music", "doc", "docs", "documents", "apk", "apks", "app", "apps", "archive", "archives", "download", "downloads", "large", "largefiles", "large files", "other files", "other")) {
            val loaded = queryMediaStoreCategory(key)
            categoryMemoryCache[key] = CachedCategory(loaded, System.currentTimeMillis(), currentMountedRoots)
            return@withContext loaded
        }

        if (!forceRefresh && cleanerData != null && currentMountedRoots == lastScannedVolumeRoots) {
            return@withContext emptyList()
        }

        val scanned = scanDeviceForCleaner()
        return@withContext when (key) {
            "image", "images" -> scanned.images.files
            "video", "videos" -> scanned.videos.files
            "audio", "music" -> scanned.audio.files
            "doc", "docs", "documents" -> scanned.documents.files
            "apk", "apks", "app", "apps" -> scanned.apps.files
            "archive", "archives" -> scanned.archives.files
            "download", "downloads" -> scanned.downloads.files
            "large", "largefiles", "large files", "other files", "other" -> scanned.large.files
            "duplicates", "duplicate" -> scanned.duplicates.files
            "empty folders", "empty_folders" -> scanned.emptyFolders.files
            else -> emptyList()
        }
    }

    suspend fun getInstalledApps(): List<InstalledAppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val packages = try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(android.content.pm.PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        } catch (e: Exception) {
            emptyList()
        }

        val result = ArrayList<InstalledAppItem>(packages.size)
        for (pkg in packages) {
            val appInfo = pkg.applicationInfo ?: continue
            val sourceDir = appInfo.publicSourceDir ?: appInfo.sourceDir ?: continue
            if (sourceDir.isBlank()) continue
            val baseFile = File(sourceDir)
            if (!baseFile.exists()) continue

            val splitPaths = appInfo.splitPublicSourceDirs?.filter { !it.isNullOrBlank() && File(it).exists() }
                ?: appInfo.splitSourceDirs?.filter { !it.isNullOrBlank() && File(it).exists() }
                ?: emptyList()
            var totalSize = baseFile.length()
            for (sp in splitPaths) {
                totalSize += File(sp).length()
            }

            val label = try {
                appInfo.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: pkg.packageName
            } catch (_: Exception) {
                pkg.packageName
            }
            val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            val vCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pkg.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkg.versionCode.toLong()
            }
            val launchIntent = try {
                pm.getLaunchIntentForPackage(pkg.packageName)
            } catch (_: Exception) {
                null
            }

            result.add(
                InstalledAppItem(
                    packageName = pkg.packageName,
                    appName = label,
                    versionName = pkg.versionName?.takeIf { it.isNotBlank() } ?: "1.0",
                    versionCode = vCode,
                    apkPath = sourceDir,
                    splitApkPaths = splitPaths,
                    apkSizeBytes = totalSize,
                    firstInstallTime = pkg.firstInstallTime,
                    lastUpdateTime = pkg.lastUpdateTime,
                    isSystemApp = isSystem,
                    isLaunchable = launchIntent != null
                )
            )
        }
        result.sortedBy { it.appName.lowercase(Locale.getDefault()) }
    }

    private fun writeInstalledAppArchive(app: InstalledAppItem, output: java.io.OutputStream) {
        if (app.splitApkPaths.isEmpty()) {
            File(app.apkPath).inputStream().use { input ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } else {
            java.util.zip.ZipOutputStream(java.io.BufferedOutputStream(output)).use { zipOut ->
                val sources = listOf(File(app.apkPath)) + app.splitApkPaths.map { File(it) }
                val usedNames = HashSet<String>()
                for ((idx, src) in sources.withIndex()) {
                    if (!src.exists()) continue
                    var entryName = src.name.ifBlank { if (idx == 0) "base.apk" else "split_$idx.apk" }
                    if (!usedNames.add(entryName)) {
                        entryName = "split_${idx}_$entryName"
                    }
                    val entry = java.util.zip.ZipEntry(entryName).apply {
                        method = java.util.zip.ZipEntry.STORED
                        size = src.length()
                        compressedSize = src.length()
                        val crc = java.util.zip.CRC32()
                        val buf = ByteArray(64 * 1024)
                        src.inputStream().use { s ->
                            while (true) {
                                val r = s.read(buf)
                                if (r <= 0) break
                                crc.update(buf, 0, r)
                            }
                        }
                        this.crc = crc.value
                    }
                    zipOut.putNextEntry(entry)
                    src.inputStream().use { input -> input.copyTo(zipOut, bufferSize = 64 * 1024) }
                    zipOut.closeEntry()
                }
            }
        }
    }

    suspend fun backupInstalledApp(app: InstalledAppItem, destDirPath: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val destDir = File(destDirPath)
            if (!destDir.exists()) destDir.mkdirs()
            val ext = if (app.splitApkPaths.isEmpty()) "apk" else "apks"
            val desiredName = sanitizeBackupFileName(app.appName, app.versionName, ext)
            var targetFile = File(destDir, desiredName)
            if (targetFile.exists()) {
                val base = desiredName.substringBeforeLast('.')
                var counter = 1
                while (targetFile.exists()) {
                    targetFile = File(destDir, "$base ($counter).$ext")
                    counter++
                }
            }
            targetFile.outputStream().use { out ->
                writeInstalledAppArchive(app, out)
                out.flush()
            }
            try {
                android.media.MediaScannerConnection.scanFile(
                    context,
                    arrayOf(targetFile.absolutePath),
                    arrayOf(if (ext == "apk") "application/vnd.android.package-archive" else "*/*"),
                    null
                )
            } catch (_: Exception) {}
            targetFile
        }
    }

    suspend fun backupInstalledAppToSaf(app: InstalledAppItem, treeUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val strings = context.appLanguageResourceContext()
            val tree = DocumentFile.fromTreeUri(context, treeUri)
                ?: throw IllegalStateException(strings.getString(R.string.installed_apps_folder_inaccessible))
            val ext = if (app.splitApkPaths.isEmpty()) "apk" else "apks"
            val mime = if (ext == "apk") "application/vnd.android.package-archive" else "application/octet-stream"
            val desiredName = sanitizeBackupFileName(app.appName, app.versionName, ext)
            var finalName = desiredName
            if (tree.findFile(finalName) != null) {
                val base = desiredName.substringBeforeLast('.')
                var counter = 1
                while (tree.findFile("$base ($counter).$ext") != null) {
                    counter++
                }
                finalName = "$base ($counter).$ext"
            }
            val doc = tree.createFile(mime, finalName)
                ?: throw IllegalStateException(strings.getString(R.string.installed_apps_create_file_failed, finalName))
            context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                writeInstalledAppArchive(app, out)
                out.flush()
            } ?: throw IllegalStateException(strings.getString(R.string.installed_apps_output_failed))
            doc.name ?: finalName
        }
    }

    suspend fun prepareShareApkFile(app: InstalledAppItem): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val shareDir = File(context.cacheDir, "shared_apks").apply { if (!exists()) mkdirs() }
            val ext = if (app.splitApkPaths.isEmpty()) "apk" else "apks"
            val fileName = sanitizeBackupFileName(app.appName, app.versionName, ext)
            val tempFile = File(shareDir, fileName)
            tempFile.outputStream().use { out ->
                writeInstalledAppArchive(app, out)
                out.flush()
            }
            tempFile
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // PRIVATE VAULT (App-private internal storage hidden from MediaStore/Gallery)
    // ═══════════════════════════════════════════════════════════════════════

    val vaultDir: File
        get() = File(context.filesDir, ".filo_vault")

    private val vaultRegistryLock = Any()

    private fun copyFileOrFolderBuffered(src: File, dst: File): Boolean {
        return try {
            if (src.isDirectory) {
                if (!dst.exists() && !dst.mkdirs()) return false
                val children = src.listFiles() ?: return true
                for (child in children) {
                    if (!copyFileOrFolderBuffered(child, File(dst, child.name))) return false
                }
                true
            } else {
                dst.parentFile?.let { if (!it.exists()) it.mkdirs() }
                src.inputStream().use { input ->
                    dst.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                        }
                    }
                }
                true
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun computeSizeFast(file: File): Long {
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length()
        var sum = 0L
        file.walkTopDown().forEach { if (it.isFile) sum += it.length() }
        return sum
    }

    private fun removeFromMediaStore(path: String) {
        try {
            val uri = android.provider.MediaStore.Files.getContentUri("external")
            val where = "${android.provider.MediaStore.MediaColumns.DATA} = ? OR ${android.provider.MediaStore.MediaColumns.DATA} LIKE ?"
            val args = arrayOf(path, "$path/%")
            context.contentResolver.delete(uri, where, args)
        } catch (_: Exception) {}
    }

    suspend fun moveToVault(paths: List<String>): Int = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext 0
        invalidateCategoryCache()
        if (!vaultDir.exists()) vaultDir.mkdirs()
        val noMedia = File(vaultDir, ".nomedia")
        if (!noMedia.exists()) {
            try { noMedia.createNewFile() } catch (_: Exception) {}
        }

        val registryFile = File(vaultDir, "vault_registry.json")
        var movedCount = 0

        val entriesToAdd = mutableListOf<JSONObject>()
        val movedSourcePaths = mutableListOf<String>()

        for (path in paths) {
            try {
                if (path.startsWith("drive_id:") || path.startsWith("mega_id:") || path.startsWith("smb_") || path.startsWith("ftp_") || path.startsWith("sftp_") || path.startsWith("webdav_") || path.startsWith("nextcloud_")) {
                    continue
                }
                val sourceFile = File(path)
                val encodedName = "${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(8)}"
                val destFile = File(vaultDir, encodedName)
                val isRestricted = path.contains("Android/data") || path.contains("Android/obb")

                var originalName = sourceFile.name
                var isDir = sourceFile.isDirectory
                var sizeBytes = 0L
                var success = false

                if (isRestricted && hasShizuku()) {
                    success = runShizukuCommand("cp -r \"$path\" \"${destFile.absolutePath}\"")
                    if (success && destFile.exists()) {
                        isDir = destFile.isDirectory
                        sizeBytes = computeSizeFast(destFile)
                        runShizukuCommand("rm -rf \"$path\"")
                    }
                } else if (sourceFile.exists()) {
                    isDir = sourceFile.isDirectory
                    sizeBytes = computeSizeFast(sourceFile)
                    success = sourceFile.renameTo(destFile)
                    if (!success) {
                        success = copyFileOrFolderBuffered(sourceFile, destFile)
                        if (success && destFile.exists()) {
                            var deleted = sourceFile.deleteRecursively()
                            if (!deleted && sourceFile.exists()) {
                                removeFromMediaStore(path)
                                if (hasShizuku()) runShizukuCommand("rm -rf \"$path\"")
                                deleted = !sourceFile.exists()
                            }
                            if (!deleted) {
                                destFile.deleteRecursively()
                                success = false
                            }
                        } else {
                            destFile.deleteRecursively()
                            success = false
                        }
                    }
                }

                if (success && destFile.exists()) {
                    removeFromMediaStore(path)
                    movedSourcePaths.add(path)
                    entriesToAdd.add(
                        JSONObject().apply {
                            put("encodedName", encodedName)
                            put("originalPath", path)
                            put("originalName", originalName)
                            put("isDirectory", isDir)
                            put("vaultedAt", System.currentTimeMillis())
                            put("sizeBytes", sizeBytes)
                        }
                    )
                    movedCount++
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        if (entriesToAdd.isNotEmpty()) {
            synchronized(vaultRegistryLock) {
                val registry = if (registryFile.exists()) {
                    try { JSONArray(registryFile.readText()) } catch (_: Exception) { JSONArray() }
                } else {
                    JSONArray()
                }
                entriesToAdd.forEach { registry.put(it) }
                registryFile.writeText(registry.toString())
            }
        }

        if (movedSourcePaths.isNotEmpty()) {
            try {
                android.media.MediaScannerConnection.scanFile(context, movedSourcePaths.toTypedArray(), null, null)
            } catch (_: Exception) {}
        }

        movedCount
    }

    suspend fun getVaultFiles(): List<FileItem> = withContext(Dispatchers.IO) {
        if (!vaultDir.exists()) return@withContext emptyList()
        val registryFile = File(vaultDir, "vault_registry.json")
        if (!registryFile.exists()) return@withContext emptyList()

        val snapshot = synchronized(vaultRegistryLock) {
            try { JSONArray(registryFile.readText()) } catch (_: Exception) { JSONArray() }
        }
        val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
        val items = mutableListOf<FileItem>()
        val validEntries = JSONArray()
        val usedIds = mutableSetOf<Int>()
        var pruned = false

        for (i in 0 until snapshot.length()) {
            val entry = snapshot.optJSONObject(i) ?: continue
            val encName = entry.optString("encodedName")
            if (encName.isEmpty()) continue
            val vaultFile = File(vaultDir, encName)
            if (!vaultFile.exists()) {
                pruned = true
                continue
            }
            validEntries.put(entry)
            val originalPath = entry.optString("originalPath")
            val originalName = entry.optString("originalName", vaultFile.name)
            val isDirectory = entry.optBoolean("isDirectory", vaultFile.isDirectory)
            val vaultedAt = entry.optLong("vaultedAt", vaultFile.lastModified())
            val sizeBytes = entry.optLong("sizeBytes", -1L).let {
                if (it >= 0L) it else computeSizeFast(vaultFile)
            }

            val ext = if (isDirectory) "" else originalName.substringAfterLast('.', "").lowercase(Locale.getDefault())
            val type = when {
                isDirectory -> "folder"
                ext in listOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg") -> "image"
                ext in listOf("mp4", "mkv", "avi", "mov", "webm") -> "video"
                ext in listOf("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus") -> "audio"
                ext in listOf("zip", "rar", "7z", "tar", "gz") -> "archive"
                ext in listOf("pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ods", "ppt", "pptx", "pptm", "pps", "ppsx", "odp", "xml", "html", "htm", "md", "csv", "tsv", "log", "rtf", "odt") -> "doc"
                ext == "apk" -> "apk"
                else -> "file"
            }
            val kind = when (type) {
                "folder" -> "folder"
                "image", "video", "audio" -> "media"
                "archive" -> "archive"
                "doc" -> "doc"
                else -> "file"
            }

            var uniqueId = encName.hashCode() and 0x7FFFFFFF
            while (!usedIds.add(uniqueId)) {
                uniqueId++
            }

            items.add(
                FileItem(
                    id = uniqueId,
                    path = vaultFile.absolutePath,
                    name = originalName,
                    type = type,
                    kind = kind,
                    size = if (isDirectory) formatSize(sizeBytes) else formatSize(sizeBytes),
                    changed = dateFormat.format(Date(vaultedAt)),
                    owner = "Vault",
                    isPinned = false,
                    isLocked = false,
                    isEmptyFolder = isDirectory && (vaultFile.list()?.isEmpty() == true),
                    sizeBytes = sizeBytes,
                    lastModified = vaultedAt,
                    originalPath = originalPath,
                    encodedVaultName = encName
                )
            )
        }

        if (pruned) {
            synchronized(vaultRegistryLock) {
                registryFile.writeText(validEntries.toString())
            }
        }

        items.sortedByDescending { it.lastModified }
    }

    suspend fun restoreFromVault(encodedNames: List<String>): Int = withContext(Dispatchers.IO) {
        if (encodedNames.isEmpty() || !vaultDir.exists()) return@withContext 0
        val registryFile = File(vaultDir, "vault_registry.json")
        if (!registryFile.exists()) return@withContext 0

        val targetSet = encodedNames.toSet()
        val snapshot = synchronized(vaultRegistryLock) {
            try { JSONArray(registryFile.readText()) } catch (_: Exception) { JSONArray() }
        }

        val remainingRegistry = JSONArray()
        val restoredPaths = mutableListOf<String>()
        var restoredCount = 0

        for (i in 0 until snapshot.length()) {
            val entry = snapshot.optJSONObject(i) ?: continue
            val encName = entry.optString("encodedName")
            if (encName !in targetSet) {
                remainingRegistry.put(entry)
                continue
            }

            val originalPath = entry.optString("originalPath")
            val originalName = entry.optString("originalName")
            val vaultFile = File(vaultDir, encName)
            if (!vaultFile.exists()) continue

            val fallbackDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val intendedDest = if (originalPath.isNotBlank()) File(originalPath) else File(fallbackDir, originalName)
            val parentDir = intendedDest.parentFile ?: fallbackDir
            if (!parentDir.exists()) parentDir.mkdirs()

            val destFile = if (intendedDest.exists()) {
                val existingNames = parentDir.list()?.toSet() ?: emptySet()
                File(parentDir, suggestNonConflictingName(originalName.ifBlank { intendedDest.name }, existingNames))
            } else {
                intendedDest
            }

            var ok = vaultFile.renameTo(destFile)
            if (!ok) {
                ok = copyFileOrFolderBuffered(vaultFile, destFile)
                if (ok && destFile.exists()) {
                    vaultFile.deleteRecursively()
                } else {
                    destFile.deleteRecursively()
                    ok = false
                }
            }

            if (ok && destFile.exists()) {
                restoredCount++
                restoredPaths.add(destFile.absolutePath)
            } else {
                remainingRegistry.put(entry)
            }
        }

        synchronized(vaultRegistryLock) {
            registryFile.writeText(remainingRegistry.toString())
        }

        if (restoredPaths.isNotEmpty()) {
            try {
                android.media.MediaScannerConnection.scanFile(context, restoredPaths.toTypedArray(), null, null)
            } catch (_: Exception) {}
        }

        restoredCount
    }

    suspend fun permanentlyDeleteVault(encodedNames: List<String>): Int = withContext(Dispatchers.IO) {
        if (encodedNames.isEmpty() || !vaultDir.exists()) return@withContext 0
        val registryFile = File(vaultDir, "vault_registry.json")
        if (!registryFile.exists()) return@withContext 0

        val targetSet = encodedNames.toSet()
        var deletedCount = 0
        synchronized(vaultRegistryLock) {
            val registry = try { JSONArray(registryFile.readText()) } catch (_: Exception) { JSONArray() }
            val newRegistry = JSONArray()
            for (i in 0 until registry.length()) {
                val entry = registry.optJSONObject(i) ?: continue
                val encName = entry.optString("encodedName")
                if (encName in targetSet) {
                    val f = File(vaultDir, encName)
                    if (!f.exists() || f.deleteRecursively()) {
                        deletedCount++
                    } else {
                        newRegistry.put(entry)
                    }
                } else {
                    newRegistry.put(entry)
                }
            }
            registryFile.writeText(newRegistry.toString())
        }
        deletedCount
    }
}

data class CleanerCategoryData(
    val categoryName: String,
    val files: ImmutableList<FileItem>,
    val totalSizeBytes: Long
)

data class CleanerData(
    val documents: CleanerCategoryData,
    val images: CleanerCategoryData,
    val videos: CleanerCategoryData,
    val audio: CleanerCategoryData,
    val apps: CleanerCategoryData,
    val emptyFolders: CleanerCategoryData,
    val duplicates: CleanerCategoryData,
    val otherBytes: Long,
    val totalStorageBytes: Long,
    val freeStorageBytes: Long,
    val archives: CleanerCategoryData = CleanerCategoryData("Archives", kotlinx.collections.immutable.persistentListOf(), 0L),
    val downloadsCount: Int = 0,
    val downloadsSizeBytes: Long = 0L,
    val largeFilesSizeBytes: Long = 0L,
    val downloads: CleanerCategoryData = CleanerCategoryData("Downloads", kotlinx.collections.immutable.persistentListOf(), 0L),
    val large: CleanerCategoryData = CleanerCategoryData("Large", kotlinx.collections.immutable.persistentListOf(), 0L)
)

fun CleanerData.removePaths(deletedPaths: Set<String>): CleanerData {
    if (deletedPaths.isEmpty()) return this
    fun filterCategory(cat: CleanerCategoryData): CleanerCategoryData {
        val remaining = cat.files.filterNot { it.path in deletedPaths }
        return cat.copy(
            files = remaining.toImmutableList(),
            totalSizeBytes = remaining.sumOf { it.sizeBytes }
        )
    }
    val newDocs = filterCategory(documents)
    val newImgs = filterCategory(images)
    val newVids = filterCategory(videos)
    val newAudio = filterCategory(audio)
    val newApps = filterCategory(apps)
    val newEmpty = filterCategory(emptyFolders)
    val newDups = filterCategory(duplicates)
    val newArch = filterCategory(archives)
    val newDown = filterCategory(downloads)
    val newLarge = filterCategory(large)

    val allOldFiles = (documents.files + images.files + videos.files + audio.files + apps.files + archives.files + downloads.files + large.files + duplicates.files).distinctBy { it.path }
    val freedBytes = allOldFiles.filter { it.path in deletedPaths }.sumOf { it.sizeBytes }
    val newFree = (freeStorageBytes + freedBytes).coerceAtMost(totalStorageBytes)
    val newOther = (otherBytes - freedBytes).coerceAtLeast(0L)

    return copy(
        documents = newDocs,
        images = newImgs,
        videos = newVids,
        audio = newAudio,
        apps = newApps,
        emptyFolders = newEmpty,
        duplicates = newDups,
        archives = newArch,
        downloads = newDown,
        large = newLarge,
        downloadsCount = newDown.files.size,
        downloadsSizeBytes = newDown.totalSizeBytes,
        largeFilesSizeBytes = newLarge.totalSizeBytes,
        freeStorageBytes = newFree,
        otherBytes = newOther
    )
}


