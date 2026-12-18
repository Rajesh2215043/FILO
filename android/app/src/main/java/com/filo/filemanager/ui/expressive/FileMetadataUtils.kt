package com.filo.filemanager.ui.expressive

import android.content.Context
import android.content.Intent
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

data class FileChecksums(
    val md5: String,
    val sha1: String,
    val sha256: String
)

data class ExifMetadata(
    val camera: String? = null,
    val dateTaken: String? = null,
    val dimensions: String? = null,
    val aperture: String? = null,
    val exposure: String? = null,
    val iso: String? = null,
    val focalLength: String? = null,
    val gpsCoordinates: String? = null,
    val orientation: String? = null,
    val software: String? = null,
    val hasGps: Boolean = false
) {
    fun toDisplayRows(): List<Pair<String, String>> = buildList {
        camera?.let { add("Camera" to it) }
        dateTaken?.let { add("Captured" to it) }
        dimensions?.let { add("Dimensions" to it) }
        aperture?.let { add("Aperture" to it) }
        exposure?.let { add("Shutter" to it) }
        iso?.let { add("ISO" to it) }
        focalLength?.let { add("Focal Length" to it) }
        gpsCoordinates?.let { add("Location (GPS)" to it) }
        orientation?.let { add("Orientation" to it) }
        software?.let { add("Software" to it) }
    }
}

object FileMetadataUtils {

    private val exifImageExts = setOf("jpg", "jpeg", "webp", "heic", "heif", "png", "dng", "tiff", "tif")

    fun canHaveExif(filePath: String): Boolean {
        if (!filePath.startsWith("/")) return false
        val ext = filePath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in exifImageExts && File(filePath).isFile
    }

    fun canStripExif(filePath: String): Boolean {
        if (!filePath.startsWith("/")) return false
        val ext = filePath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("jpg", "jpeg") && File(filePath).isFile
    }

    suspend fun computeChecksums(path: String): FileChecksums? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.isFile) return@withContext null
        try {
            val md5 = MessageDigest.getInstance("MD5")
            val sha1 = MessageDigest.getInstance("SHA-1")
            val sha256 = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    md5.update(buffer, 0, read)
                    sha1.update(buffer, 0, read)
                    sha256.update(buffer, 0, read)
                }
            }
            FileChecksums(
                md5 = md5.digest().toHexString(),
                sha1 = sha1.digest().toHexString(),
                sha256 = sha256.digest().toHexString()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun ByteArray.toHexString(): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    suspend fun readExifMetadata(path: String): ExifMetadata? = withContext(Dispatchers.IO) {
        if (!canHaveExif(path)) return@withContext null
        try {
            val exif = ExifInterface(path)
            val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim()
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()
            val camera = listOfNotNull(make, model)
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" ")
                .ifBlank { null }

            val dateTaken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)

            val w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            val h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            val dims = if (w > 0 && h > 0) "$w × $h" else null

            val fNum = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" }
            val expRaw = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()
            val exp = expRaw?.let {
                if (it in 0.00001..0.5) "1/${Math.round(1.0 / it)}s"
                else String.format(Locale.US, "%.2fs", it)
            }
            val iso = exif.getAttribute("PhotographicSensitivity")
                ?: @Suppress("DEPRECATION") exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
            val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
                .takeIf { it > 0 }
                ?.let { String.format(Locale.US, "%.1f mm", it) }

            val latLong = FloatArray(2)
            @Suppress("DEPRECATION")
            val hasGps = exif.getLatLong(latLong)
            val gpsText = if (hasGps) {
                String.format(Locale.US, "%.5f, %.5f", latLong[0], latLong[1])
            } else null

            val orient = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)) {
                ExifInterface.ORIENTATION_NORMAL -> "Normal"
                ExifInterface.ORIENTATION_ROTATE_90 -> "Rotated 90°"
                ExifInterface.ORIENTATION_ROTATE_180 -> "Rotated 180°"
                ExifInterface.ORIENTATION_ROTATE_270 -> "Rotated 270°"
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> "Flipped H"
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> "Flipped V"
                else -> null
            }
            val software = exif.getAttribute(ExifInterface.TAG_SOFTWARE)?.trim()?.ifBlank { null }

            val meta = ExifMetadata(
                camera = camera,
                dateTaken = dateTaken,
                dimensions = dims,
                aperture = fNum,
                exposure = exp,
                iso = iso?.let { "ISO $it" },
                focalLength = focal,
                gpsCoordinates = gpsText,
                orientation = orient,
                software = software,
                hasGps = hasGps
            )
            if (meta.toDisplayRows().isEmpty()) null else meta
        } catch (_: Exception) {
            null
        }
    }

    suspend fun shareWithoutLocation(context: Context, sourcePath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val src = File(sourcePath)
            if (!src.exists() || !src.isFile) return@withContext false
            val cacheDir = File(context.cacheDir, "stripped_share").apply { mkdirs() }
            val outFile = File(cacheDir, "clean_${src.name}")
            src.copyTo(outFile, overwrite = true)

            val exif = ExifInterface(outFile.absolutePath)
            val tagsToClear = listOf(
                ExifInterface.TAG_GPS_LATITUDE,
                ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE,
                ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE,
                ExifInterface.TAG_GPS_ALTITUDE_REF,
                ExifInterface.TAG_GPS_TIMESTAMP,
                ExifInterface.TAG_GPS_DATESTAMP,
                ExifInterface.TAG_GPS_PROCESSING_METHOD,
                ExifInterface.TAG_MAKE,
                ExifInterface.TAG_MODEL,
                ExifInterface.TAG_SOFTWARE
            )
            for (tag in tagsToClear) {
                exif.setAttribute(tag, null)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION, null)
                exif.setAttribute(ExifInterface.TAG_GPS_SPEED, null)
            }
            exif.saveAttributes()

            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(Intent.createChooser(intent, "Share without EXIF"))
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
