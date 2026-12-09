package com.filo.filemanager.data

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import java.io.File

data class StorageVolumeInfo(
    val path: String,
    val label: String,
    val isPrimary: Boolean,
    val isRemovable: Boolean
)

object StorageUtils {

    private fun normalizeMountPath(rawPath: String): String {
        var clean = rawPath.trim()
        if (clean.startsWith("/mnt/media_rw/")) {
            clean = clean.replaceFirst("/mnt/media_rw/", "/storage/")
        }
        if (clean.length > 1 && clean.endsWith("/")) {
            clean = clean.dropLast(1)
        }
        return clean
    }

    private fun canonicalKey(path: String): String {
        return try {
            File(path).canonicalPath
        } catch (_: Exception) {
            normalizeMountPath(path)
        }
    }

    /**
     * Returns all mounted, readable storage roots (Internal Storage + mounted SD Cards / USB OTG),
     * deduplicated by canonical path with Primary storage first.
     */
    fun getAllMountedStorageRoots(context: Context): List<StorageVolumeInfo> {
        val result = mutableListOf<StorageVolumeInfo>()
        val seenKeys = HashSet<String>()

        fun tryAdd(rawPath: String?, label: String, isPrimary: Boolean, isRemovable: Boolean) {
            if (rawPath.isNullOrBlank()) return
            val path = normalizeMountPath(rawPath)
            if (path == "/storage" || path == "/storage/self" || path == "/storage/emulated") return
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return
            val key = canonicalKey(path)
            if (seenKeys.add(key)) {
                result.add(
                    StorageVolumeInfo(
                        path = path,
                        label = label,
                        isPrimary = isPrimary,
                        isRemovable = isRemovable
                    )
                )
            }
        }

        // 0. Always include primary external storage root first if mounted
        try {
            val envState = Environment.getExternalStorageState()
            if (envState == Environment.MEDIA_MOUNTED || envState == Environment.MEDIA_MOUNTED_READ_ONLY) {
                val primary = Environment.getExternalStorageDirectory()
                tryAdd(primary.absolutePath, "Internal storage", isPrimary = true, isRemovable = false)
            }
        } catch (_: Exception) {}

        // 1. StorageManager.storageVolumes (API 24+)
        try {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            if (sm != null) {
                for (volume in sm.storageVolumes) {
                    val state = volume.state
                    if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                        continue
                    }
                    val desc = try {
                        volume.getDescription(context)
                    } catch (_: Exception) {
                        null
                    }?.takeIf { it.isNotBlank() } ?: if (volume.isPrimary) "Internal storage" else "SD Card"

                    var resolvedPath: String? = null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        resolvedPath = volume.directory?.absolutePath
                    }
                    if (resolvedPath.isNullOrBlank()) {
                        val uuid = volume.uuid
                        if (!uuid.isNullOrEmpty()) {
                            resolvedPath = "/storage/$uuid"
                        }
                    }
                    if (resolvedPath.isNullOrBlank()) {
                        try {
                            val getPathMethod = volume.javaClass.getMethod("getPath")
                            resolvedPath = getPathMethod.invoke(volume) as? String
                        } catch (_: Exception) {}
                    }
                    tryAdd(resolvedPath, desc, isPrimary = volume.isPrimary, isRemovable = volume.isRemovable)
                }
            }
        } catch (_: Exception) {}

        // 2. ContextCompat.getExternalFilesDirs fallback
        try {
            val externalDirs = ContextCompat.getExternalFilesDirs(context, null)
            for (dir in externalDirs) {
                if (dir == null) continue
                val normalized = normalizeMountPath(dir.absolutePath)
                val idx = normalized.indexOf("/Android", ignoreCase = true)
                val rootPath = if (idx != -1) normalized.substring(0, idx) else normalized
                val isPrimary = rootPath.contains("/emulated/0")
                tryAdd(
                    rootPath,
                    if (isPrimary) "Internal storage" else "External storage",
                    isPrimary = isPrimary,
                    isRemovable = !isPrimary
                )
            }
        } catch (_: Exception) {}

        // 3. /proc/mounts fallback for secondary / OTG volumes
        try {
            val mountsFile = File("/proc/mounts")
            if (mountsFile.exists() && mountsFile.canRead()) {
                mountsFile.useLines { lines ->
                    lines.forEach { line ->
                        val parts = line.split("\\s+".toRegex())
                        if (parts.size >= 2) {
                            val mp = parts[1]
                            if (mp.startsWith("/storage/") &&
                                !mp.startsWith("/storage/emulated") &&
                                !mp.startsWith("/storage/self") &&
                                mp != "/storage"
                            ) {
                                tryAdd(mp, "SD Card", isPrimary = false, isRemovable = true)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        // 4. Direct /storage scan fallback
        try {
            val storageDir = File("/storage")
            if (storageDir.exists() && storageDir.isDirectory) {
                storageDir.listFiles()?.forEach { file ->
                    val name = file.name
                    if (file.isDirectory &&
                        name != "emulated" &&
                        name != "self" &&
                        name != "knox" &&
                        !name.startsWith(".")
                    ) {
                        tryAdd(file.absolutePath, "SD Card", isPrimary = false, isRemovable = true)
                    }
                }
            }
        } catch (_: Exception) {}

        return result
    }

    /**
     * Resolves the mounted root path of the primary secondary/removable storage (SD Card / OTG).
     * Returns an accessible path like "/storage/1234-5678", or null if no SD Card is present.
     */
    fun getSdCardPath(context: Context): String? {
        getAllMountedStorageRoots(context).firstOrNull { !it.isPrimary }?.let { return it.path }

        // Fallback if volume isn't directly readable via File.canRead() yet
        try {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            if (sm != null) {
                for (volume in sm.storageVolumes) {
                    if (!volume.isPrimary) {
                        val state = volume.state
                        if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                            continue
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            volume.directory?.absolutePath?.let { return normalizeMountPath(it) }
                        }
                        val uuid = volume.uuid
                        if (!uuid.isNullOrEmpty()) {
                            return "/storage/$uuid"
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        return null
    }

    /**
     * Calculates storage stats (Total GB, Free GB) for the given SD card path or context.
     */
    fun getSdCardStats(context: Context, path: String?): Pair<Float, Float> {
        val resolvedPath = path ?: getSdCardPath(context)
        if (resolvedPath != null) {
            try {
                val stat = StatFs(resolvedPath)
                val totalGb = stat.totalBytes.toFloat() / (1024f * 1024f * 1024f)
                val freeGb = stat.availableBytes.toFloat() / (1024f * 1024f * 1024f)
                if (totalGb > 0f) return Pair(totalGb, freeGb)
            } catch (_: Exception) {}
        }

        try {
            val dirs = ContextCompat.getExternalFilesDirs(context, null)
            val primaryRoot = Environment.getExternalStorageDirectory().absolutePath
            for (dir in dirs) {
                if (dir != null && !dir.path.contains("emulated") && !dir.path.startsWith(primaryRoot)) {
                    try {
                        val stat = StatFs(dir.path)
                        val totalGb = stat.totalBytes.toFloat() / (1024f * 1024f * 1024f)
                        val freeGb = stat.availableBytes.toFloat() / (1024f * 1024f * 1024f)
                        if (totalGb > 0f) return Pair(totalGb, freeGb)
                    } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}

        return Pair(0f, 0f)
    }

    /**
     * Determines whether the given location represents the SD Card or removable volume.
     */
    fun isSdCardLocation(location: String, sdCardPath: String?): Boolean {
        if (location == "sd" || location.startsWith("sd:") || location.startsWith("sd/")) return true
        if (sdCardPath != null && (location == sdCardPath || location.startsWith("$sdCardPath/"))) return true
        if (location.startsWith("/storage/") && !location.startsWith("/storage/emulated") && !location.startsWith("/storage/self")) return true
        if (location.startsWith("/mnt/media_rw/")) return true
        return false
    }
}
