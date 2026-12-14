package com.filo.filemanager.data

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Locale

data class StorageVolumeInfo(
    val path: String,
    val label: String,
    val isPrimary: Boolean,
    val isRemovable: Boolean,
    val id: String = if (isPrimary) "internal" else "sd",
    val rawPath: String? = path,
    val uuid: String? = null,
    val volumeKey: String = uuid ?: path,
    val isUsbOtg: Boolean = false,
    val hasDirectAccess: Boolean = true,
    val needsSafPermission: Boolean = false,
    val safTreeUri: String? = null,
    val totalGb: Float = 0f,
    val freeGb: Float = 0f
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

    private fun canDirectlyList(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return false
        return try {
            dir.listFiles() != null
        } catch (_: Exception) {
            false
        }
    }

    private fun readUsbBlockMountPoints(): Set<String> {
        val usbMountPoints = HashSet<String>()
        try {
            val mountsFile = File("/proc/mounts")
            if (mountsFile.exists() && mountsFile.canRead()) {
                mountsFile.useLines { lines ->
                    lines.forEach { line ->
                        val parts = line.split("\\s+".toRegex())
                        if (parts.size >= 2) {
                            val dev = parts[0]
                            val mp = parts[1]
                            if (dev.startsWith("/dev/block/sd") ||
                                dev.contains("usb", ignoreCase = true) ||
                                (dev.startsWith("/dev/fuse") && mp.startsWith("/storage/")) ||
                                mp.startsWith("/mnt/media_rw/")
                            ) {
                                if (dev.startsWith("/dev/block/sd") || dev.contains("usb", ignoreCase = true)) {
                                    usbMountPoints.add(normalizeMountPath(mp))
                                }
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return usbMountPoints
    }

    fun isUsbMassStorageConnected(context: Context): Boolean {
        return try {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
            usbManager.deviceList.values.any { device ->
                if (device.deviceClass == UsbConstants.USB_CLASS_MASS_STORAGE) return@any true
                for (i in 0 until device.interfaceCount) {
                    if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE) {
                        return@any true
                    }
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveVolumePath(volume: StorageVolume): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            volume.directory?.absolutePath?.let { return normalizeMountPath(it) }
        }
        val uuid = volume.uuid
        if (!uuid.isNullOrBlank()) {
            val storageCandidate = "/storage/$uuid"
            if (File(storageCandidate).exists()) return storageCandidate
            val mediaRwCandidate = "/mnt/media_rw/$uuid"
            if (File(mediaRwCandidate).exists()) return mediaRwCandidate
            return storageCandidate
        }
        return try {
            val getPathMethod = volume.javaClass.getMethod("getPath")
            (getPathMethod.invoke(volume) as? String)?.let { normalizeMountPath(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun getVolumeSysId(volume: StorageVolume): String? {
        return try {
            val m = volume.javaClass.getMethod("getId")
            m.invoke(volume) as? String
        } catch (_: Exception) {
            null
        }
    }

    private fun isLikelyUsbVolume(
        context: Context,
        label: String,
        rawPath: String?,
        sysId: String?,
        usbMountPoints: Set<String>
    ): Boolean {
        val lowerLabel = label.lowercase(Locale.getDefault())
        if (lowerLabel.contains("usb") ||
            lowerLabel.contains("otg") ||
            lowerLabel.contains("mass storage") ||
            lowerLabel.contains("flash") ||
            lowerLabel.contains("thumb")
        ) {
            return true
        }
        // Android VolumeInfo IDs: "public:8,1" (major 8 = SCSI/USB disk), "public:179,65" (major 179 = MMC/SD)
        if (!sysId.isNullOrBlank() && sysId.contains("8,")) {
            return true
        }
        if (rawPath != null && normalizeMountPath(rawPath) in usbMountPoints) {
            return true
        }
        if (isUsbMassStorageConnected(context) && !lowerLabel.contains("sd")) {
            return true
        }
        return false
    }

    private fun statPathGb(path: String?): Pair<Float, Float>? {
        if (path.isNullOrBlank()) return null
        return try {
            val dir = File(path)
            if (!dir.exists()) return null
            val stat = StatFs(dir.absolutePath)
            val totalGb = stat.totalBytes.toFloat() / (1024f * 1024f * 1024f)
            val freeGb = stat.availableBytes.toFloat() / (1024f * 1024f * 1024f)
            if (totalGb > 0f) totalGb to freeGb else null
        } catch (_: Exception) {
            null
        }
    }

    private fun statExternalFilesDirForUuid(context: Context, uuid: String?, rawPath: String?): Pair<Float, Float>? {
        try {
            val dirs = ContextCompat.getExternalFilesDirs(context, null)
            for (dir in dirs) {
                if (dir == null) continue
                val p = dir.absolutePath
                val matchesUuid = !uuid.isNullOrBlank() && p.contains(uuid, ignoreCase = true)
                val matchesRaw = !rawPath.isNullOrBlank() && p.startsWith(normalizeMountPath(rawPath))
                if (matchesUuid || matchesRaw) {
                    val stats = statPathGb(p)
                    if (stats != null) return stats
                }
            }
        } catch (_: Exception) {}
        return null
    }

    /**
     * Enumerates all mounted external removable volumes (SD cards and USB OTG drives),
     * supporting both direct filesystem access (MANAGE_EXTERNAL_STORAGE) and SAF persisted tree fallback.
     */
    fun getExternalStorageVolumes(context: Context): List<StorageVolumeInfo> {
        val result = mutableListOf<StorageVolumeInfo>()
        val seenKeys = HashSet<String>()
        val usbMountPoints = readUsbBlockMountPoints()
        val primaryRoot = runCatching { canonicalKey(Environment.getExternalStorageDirectory().absolutePath) }.getOrNull()

        // 1. StorageManager.storageVolumes (canonical source on Android 7+)
        try {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            if (sm != null) {
                for (volume in sm.storageVolumes) {
                    if (volume.isPrimary) continue
                    val state = volume.state
                    if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                        continue
                    }

                    val uuid = volume.uuid?.takeIf { it.isNotBlank() }
                    val rawPath = resolveVolumePath(volume)
                    val canonical = rawPath?.let { canonicalKey(it) }
                    if (canonical != null && canonical == primaryRoot) continue

                    val volumeKey = uuid ?: rawPath ?: continue
                    val dedupKey = uuid?.lowercase(Locale.getDefault()) ?: canonical ?: volumeKey
                    if (!seenKeys.add(dedupKey)) continue

                    val sysId = getVolumeSysId(volume)
                    val desc = try {
                        volume.getDescription(context)
                    } catch (_: Exception) {
                        null
                    }?.takeIf { it.isNotBlank() }

                    val isUsb = isLikelyUsbVolume(context, desc.orEmpty(), rawPath, sysId, usbMountPoints)
                    val label = desc ?: if (isUsb) "USB Drive" else "SD Card"

                    val directFile = rawPath?.let { File(it) }
                    val altMediaRw = uuid?.let { File("/mnt/media_rw/$it") }
                    val directPath = when {
                        directFile != null && canDirectlyList(directFile) -> directFile.absolutePath
                        altMediaRw != null && canDirectlyList(altMediaRw) -> altMediaRw.absolutePath
                        else -> null
                    }

                    val persistedSafUri = SafStorageHelper.getPersistedTreeUri(context, uuid, volumeKey)
                    val hasDirectAccess = directPath != null
                    val effectivePath = when {
                        hasDirectAccess -> directPath!!
                        persistedSafUri != null -> SafStorageHelper.makeSafLocation(Uri.parse(persistedSafUri), "ROOT")
                        else -> rawPath ?: "usb_pending::$volumeKey"
                    }
                    val needsSaf = !hasDirectAccess && persistedSafUri == null

                    val stats = statPathGb(directPath ?: rawPath)
                        ?: statExternalFilesDirForUuid(context, uuid, rawPath)
                        ?: persistedSafUri?.let { SafStorageHelper.queryTreeCapacityGb(context, Uri.parse(it)) }
                        ?: (0f to 0f)

                    val stableId = if (isUsb) "usb_${uuid ?: volumeKey.hashCode()}" else "sd_${uuid ?: volumeKey.hashCode()}"

                    result.add(
                        StorageVolumeInfo(
                            path = effectivePath,
                            label = label,
                            isPrimary = false,
                            isRemovable = true,
                            id = stableId,
                            rawPath = directPath ?: rawPath,
                            uuid = uuid,
                            volumeKey = volumeKey,
                            isUsbOtg = isUsb,
                            hasDirectAccess = hasDirectAccess,
                            needsSafPermission = needsSaf,
                            safTreeUri = persistedSafUri,
                            totalGb = stats.first,
                            freeGb = stats.second
                        )
                    )
                }
            }
        } catch (_: Exception) {}

        // 2. Fallback: /proc/mounts and /storage/ scan for OTG mounts hidden from StorageManager
        val extraCandidates = mutableListOf<Pair<String, Boolean>>()
        try {
            val mountsFile = File("/proc/mounts")
            if (mountsFile.exists() && mountsFile.canRead()) {
                mountsFile.useLines { lines ->
                    lines.forEach { line ->
                        val parts = line.split("\\s+".toRegex())
                        if (parts.size >= 2) {
                            val dev = parts[0]
                            val mp = normalizeMountPath(parts[1])
                            if ((mp.startsWith("/storage/") || mp.startsWith("/mnt/media_rw/")) &&
                                !mp.startsWith("/storage/emulated") &&
                                !mp.startsWith("/storage/self") &&
                                mp != "/storage"
                            ) {
                                val isUsb = dev.startsWith("/dev/block/sd") || dev.contains("usb", ignoreCase = true) || mp in usbMountPoints
                                extraCandidates.add(mp to isUsb)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}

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
                        val mp = normalizeMountPath(file.absolutePath)
                        val isUsb = mp in usbMountPoints || isUsbMassStorageConnected(context)
                        extraCandidates.add(mp to isUsb)
                    }
                }
            }
        } catch (_: Exception) {}

        for ((candidatePath, candidateUsb) in extraCandidates) {
            val dir = File(candidatePath)
            val uuid = dir.name.takeIf { it.isNotBlank() }
            val canonical = canonicalKey(candidatePath)
            if (canonical == primaryRoot) continue
            val dedupByUuid = uuid?.lowercase(Locale.getDefault())
            val alreadyPresent = result.any { existing ->
                (dedupByUuid != null && existing.uuid?.equals(dedupByUuid, ignoreCase = true) == true) ||
                    existing.rawPath?.let { canonicalKey(it) } == canonical ||
                    existing.path == candidatePath
            }
            if (alreadyPresent) continue

            val hasDirect = canDirectlyList(dir)
            val persistedSaf = SafStorageHelper.getPersistedTreeUri(context, uuid, uuid ?: candidatePath)
            if (!hasDirect && persistedSaf == null && !dir.exists()) continue

            val effectivePath = when {
                hasDirect -> candidatePath
                persistedSaf != null -> SafStorageHelper.makeSafLocation(Uri.parse(persistedSaf), "ROOT")
                else -> candidatePath
            }
            val stats = statPathGb(candidatePath)
                ?: statExternalFilesDirForUuid(context, uuid, candidatePath)
                ?: persistedSaf?.let { SafStorageHelper.queryTreeCapacityGb(context, Uri.parse(it)) }
                ?: (0f to 0f)
            if (stats.first <= 0f && !hasDirect && persistedSaf == null) continue

            seenKeys.add(dedupByUuid ?: canonical)
            val isUsb = candidateUsb || isUsbMassStorageConnected(context)
            result.add(
                StorageVolumeInfo(
                    path = effectivePath,
                    label = if (isUsb) "USB Drive ($uuid)" else "SD Card",
                    isPrimary = false,
                    isRemovable = true,
                    id = if (isUsb) "usb_${uuid ?: candidatePath.hashCode()}" else "sd_${uuid ?: candidatePath.hashCode()}",
                    rawPath = candidatePath,
                    uuid = uuid,
                    volumeKey = uuid ?: candidatePath,
                    isUsbOtg = isUsb,
                    hasDirectAccess = hasDirect,
                    needsSafPermission = !hasDirect && persistedSaf == null,
                    safTreeUri = persistedSaf,
                    totalGb = stats.first,
                    freeGb = stats.second
                )
            )
        }

        return result
    }

    /**
     * Builds an ACTION_OPEN_DOCUMENT_TREE intent pre-targeted to the given storage volume (when supported).
     */
    fun createOpenDocumentTreeIntentForVolume(context: Context, uuid: String?): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                val targetVol = sm?.storageVolumes?.firstOrNull { vol ->
                    !vol.isPrimary && (uuid == null || vol.uuid.equals(uuid, ignoreCase = true))
                }
                if (targetVol != null) {
                    return targetVol.createOpenDocumentTreeIntent()
                }
            } catch (_: Exception) {}
        }
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            if (!uuid.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val initialUri = DocumentsContract.buildRootUri("com.android.externalstorage.documents", uuid)
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
            }
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
    }

    /**
     * Returns all mounted, directly-readable storage roots (Internal Storage + mounted SD Cards / USB OTG),
     * deduplicated by canonical path with Primary storage first.
     */
    fun getAllMountedStorageRoots(context: Context): List<StorageVolumeInfo> {
        val result = mutableListOf<StorageVolumeInfo>()
        val seenKeys = HashSet<String>()

        fun tryAdd(info: StorageVolumeInfo) {
            if (info.path.isBlank() || SafStorageHelper.isSafLocation(info.path) || info.path.startsWith("usb_pending::")) return
            val path = normalizeMountPath(info.path)
            if (path == "/storage" || path == "/storage/self" || path == "/storage/emulated") return
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return
            val key = canonicalKey(path)
            if (seenKeys.add(key)) {
                result.add(info.copy(path = path))
            }
        }

        // 0. Always include primary external storage root first if mounted
        try {
            val envState = Environment.getExternalStorageState()
            if (envState == Environment.MEDIA_MOUNTED || envState == Environment.MEDIA_MOUNTED_READ_ONLY) {
                val primary = Environment.getExternalStorageDirectory()
                val stats = statPathGb(primary.absolutePath) ?: (0f to 0f)
                tryAdd(
                    StorageVolumeInfo(
                        path = primary.absolutePath,
                        label = "Internal storage",
                        isPrimary = true,
                        isRemovable = false,
                        id = "internal",
                        totalGb = stats.first,
                        freeGb = stats.second
                    )
                )
            }
        } catch (_: Exception) {}

        // 1. Directly accessible external volumes (SD Card & USB OTG)
        getExternalStorageVolumes(context).forEach { vol ->
            if (vol.hasDirectAccess) {
                tryAdd(vol)
            }
        }

        return result
    }

    /**
     * Resolves the mounted root path of the primary secondary/removable storage (SD Card / OTG).
     * Returns an accessible path like "/storage/1234-5678", or SAF location if granted, or null if absent.
     */
    fun getSdCardPath(context: Context): String? {
        getAllMountedStorageRoots(context).firstOrNull { !it.isPrimary }?.let { return it.path }
        getExternalStorageVolumes(context).firstOrNull { !it.needsSafPermission }?.let { return it.path }
        getExternalStorageVolumes(context).firstOrNull()?.let { return it.rawPath ?: it.path }
        return null
    }

    /**
     * Calculates storage stats (Total GB, Free GB) for the given SD card / OTG path or context.
     */
    fun getSdCardStats(context: Context, path: String?): Pair<Float, Float> {
        if (path != null && SafStorageHelper.isSafLocation(path)) {
            SafStorageHelper.parseSafLocation(path)?.let { (treeUri, _) ->
                SafStorageHelper.queryTreeCapacityGb(context, treeUri)?.let { return it }
            }
        }
        val resolvedPath = path ?: getSdCardPath(context)
        if (resolvedPath != null && !SafStorageHelper.isSafLocation(resolvedPath)) {
            statPathGb(resolvedPath)?.let { return it }
        }

        getExternalStorageVolumes(context).firstOrNull { it.totalGb > 0f }?.let {
            return it.totalGb to it.freeGb
        }

        try {
            val dirs = ContextCompat.getExternalFilesDirs(context, null)
            val primaryRoot = Environment.getExternalStorageDirectory().absolutePath
            for (dir in dirs) {
                if (dir != null && !dir.path.contains("emulated") && !dir.path.startsWith(primaryRoot)) {
                    statPathGb(dir.path)?.let { return it }
                }
            }
        } catch (_: Exception) {}

        return Pair(0f, 0f)
    }

    /**
     * Determines whether the given location represents an SD Card or external removable USB OTG volume.
     */
    fun isSdCardLocation(location: String, sdCardPath: String?): Boolean {
        if (location == "sd" || location.startsWith("sd:") || location.startsWith("sd/")) return true
        if (SafStorageHelper.isSafLocation(location) || location.startsWith("usb_pending::")) return true
        if (sdCardPath != null && (location == sdCardPath || location.startsWith("$sdCardPath/"))) return true
        if (location.startsWith("/storage/") && !location.startsWith("/storage/emulated") && !location.startsWith("/storage/self")) return true
        if (location.startsWith("/mnt/media_rw/")) return true
        return false
    }
}
