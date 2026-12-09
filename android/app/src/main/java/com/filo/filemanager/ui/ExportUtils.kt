package com.filo.filemanager.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.media.MediaScannerConnection
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.filo.filemanager.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class ExportImageFormat(val extension: String, val mimeType: String, val label: String) {
    JPEG("jpg", "image/jpeg", "JPEG"),
    PNG("png", "image/png", "PNG")
}

enum class PdfPageSizeOption(val label: String, val subtitle: String) {
    FIT_IMAGE("Fit to Image", "Match each image's dimensions"),
    A4_PORTRAIT("A4 Portrait", "Standard vertical document"),
    A4_LANDSCAPE("A4 Landscape", "Wide horizontal document")
}

sealed class ExportDestination {
    data class LocalFolder(val folderPath: String) : ExportDestination()
    data class SafTree(val treeUri: Uri) : ExportDestination()
    object ShareOnly : ExportDestination()
}

data class ExportBatchResult(
    val exportedCount: Int,
    val outputNames: List<String>,
    val shareUris: List<Uri>,
    val message: String
)

sealed class PdfTextExportOutcome {
    data class Success(val result: ExportBatchResult) : PdfTextExportOutcome()
    object NoTextLayerDetected : PdfTextExportOutcome()
    data class Error(val message: String) : PdfTextExportOutcome()
}

object ExportUtils {

    fun parsePageRange(rawInput: String, pageCount: Int): Result<List<Int>> {
        if (pageCount <= 0) return Result.failure(IllegalArgumentException("Document has no pages."))
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter page numbers or ranges (e.g. 1-3, 5)."))
        }
        val selected = linkedSetOf<Int>()
        val tokens = trimmed.split(",")
        for (token in tokens) {
            val part = token.trim()
            if (part.isEmpty()) continue
            if (part.contains("-")) {
                val bounds = part.split("-")
                if (bounds.size != 2) {
                    return Result.failure(IllegalArgumentException("Invalid range \"$part\". Use format like 1-3."))
                }
                val start = bounds[0].trim().toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page number in \"$part\"."))
                val end = bounds[1].trim().toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page number in \"$part\"."))
                if (start < 1 || end < 1 || start > end || end > pageCount) {
                    return Result.failure(IllegalArgumentException("Range \"$part\" is out of bounds (1–$pageCount)."))
                }
                for (p in start..end) {
                    selected.add(p - 1)
                }
            } else {
                val page = part.toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page number \"$part\"."))
                if (page < 1 || page > pageCount) {
                    return Result.failure(IllegalArgumentException("Page $page is out of range (1–$pageCount)."))
                }
                selected.add(page - 1)
            }
        }
        if (selected.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid pages specified."))
        }
        return Result.success(selected.toList().sorted())
    }

    private fun resolveUniqueLocalFile(dir: File, desiredName: String): File {
        if (!dir.exists()) dir.mkdirs()
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun resolveUniqueSafName(tree: DocumentFile, desiredName: String): String {
        if (tree.findFile(desiredName) == null) return desiredName
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = "$base ($counter)$ext"
            if (tree.findFile(candidate) == null) return candidate
            counter++
        }
    }

    private fun writeBytesToDestination(
        context: Context,
        destination: ExportDestination,
        fileName: String,
        mimeType: String,
        writeContent: (OutputStream) -> Unit
    ): Pair<String, Uri?> {
        return when (destination) {
            is ExportDestination.LocalFolder -> {
                val dir = File(destination.folderPath)
                val outFile = resolveUniqueLocalFile(dir, fileName)
                FileOutputStream(outFile).use(writeContent)
                try {
                    MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
                } catch (_: Exception) {}
                val uri = runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                }.getOrNull()
                outFile.name to uri
            }
            is ExportDestination.SafTree -> {
                val tree = DocumentFile.fromTreeUri(context, destination.treeUri)
                    ?: throw IllegalStateException("Selected folder is no longer accessible.")
                val uniqueName = resolveUniqueSafName(tree, fileName)
                val docFile = tree.createFile(mimeType, uniqueName)
                    ?: throw IllegalStateException("Unable to create \"$uniqueName\" in selected folder.")
                context.contentResolver.openOutputStream(docFile.uri)?.use(writeContent)
                    ?: throw IllegalStateException("Unable to open output stream for \"$uniqueName\".")
                (docFile.name ?: uniqueName) to docFile.uri
            }
            is ExportDestination.ShareOnly -> {
                val shareDir = File(context.cacheDir, "export_share").apply { if (!exists()) mkdirs() }
                val outFile = File(shareDir, fileName)
                FileOutputStream(outFile).use(writeContent)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                outFile.name to uri
            }
        }
    }

    fun launchShareIntent(
        context: Context,
        uris: List<Uri>,
        mimeType: String,
        chooserTitle: String
    ) {
        if (uris.isEmpty()) return
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun sharePlainText(context: Context, text: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    suspend fun exportPdfAsImages(
        context: Context,
        renderer: NativePdfRenderer,
        sourceName: String,
        pageIndices: List<Int>,
        format: ExportImageFormat,
        jpegQuality: Int,
        destination: ExportDestination,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<ExportBatchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val totalPages = renderer.pageCount
            require(totalPages > 0) { "PDF has no pages." }
            val validIndices = pageIndices.filter { it in 0 until totalPages }.distinct()
            require(validIndices.isNotEmpty()) { "No valid pages selected." }

            val baseName = sourceName.substringBeforeLast('.').ifBlank { "document" }
            val padWidth = totalPages.toString().length.coerceAtLeast(2)
            val compressFormat = if (format == ExportImageFormat.PNG) {
                Bitmap.CompressFormat.PNG
            } else {
                Bitmap.CompressFormat.JPEG
            }
            val safeQuality = jpegQuality.coerceIn(50, 100)

            val outputNames = mutableListOf<String>()
            val shareUris = mutableListOf<Uri>()

            validIndices.forEachIndexed { idx, pageIndex ->
                onProgress(idx + 1, validIndices.size)
                val bitmap = renderer.renderPage(pageIndex, 1800)
                    ?: renderer.renderPage(pageIndex, 1200)
                    ?: throw IllegalStateException("Failed to render page ${pageIndex + 1}.")

                try {
                    val pageNum = String.format(Locale.US, "%0${padWidth}d", pageIndex + 1)
                    val fileName = "${baseName}_page_${pageNum}.${format.extension}"
                    val (savedName, uri) = writeBytesToDestination(
                        context = context,
                        destination = destination,
                        fileName = fileName,
                        mimeType = format.mimeType
                    ) { out ->
                        bitmap.compress(compressFormat, if (format == ExportImageFormat.PNG) 100 else safeQuality, out)
                    }
                    outputNames.add(savedName)
                    if (uri != null) shareUris.add(uri)
                } finally {
                    bitmap.recycle()
                }
            }

            val msg = when (destination) {
                is ExportDestination.ShareOnly -> "Ready to share ${outputNames.size} ${format.label} image(s)"
                is ExportDestination.LocalFolder -> "Saved ${outputNames.size} ${format.label} image(s) to ${File(destination.folderPath).name}"
                is ExportDestination.SafTree -> "Saved ${outputNames.size} ${format.label} image(s)"
            }
            ExportBatchResult(
                exportedCount = outputNames.size,
                outputNames = outputNames,
                shareUris = shareUris,
                message = msg
            )
        }
    }

    suspend fun exportPdfAsText(
        context: Context,
        renderer: NativePdfRenderer,
        sourceName: String,
        pageIndices: List<Int>,
        destination: ExportDestination
    ): PdfTextExportOutcome = withContext(Dispatchers.IO) {
        try {
            val extracted = renderer.extractTextForPages(pageIndices)
            if (extracted.isBlank()) {
                return@withContext PdfTextExportOutcome.NoTextLayerDetected
            }
            val baseName = sourceName.substringBeforeLast('.').ifBlank { "document" }
            val fileName = "${baseName}.txt"
            val (savedName, uri) = writeBytesToDestination(
                context = context,
                destination = destination,
                fileName = fileName,
                mimeType = "text/plain"
            ) { out ->
                out.write(extracted.toByteArray(Charsets.UTF_8))
            }
            val msg = when (destination) {
                is ExportDestination.ShareOnly -> "Text extracted for sharing"
                is ExportDestination.LocalFolder -> "Saved \"$savedName\" to ${File(destination.folderPath).name}"
                is ExportDestination.SafTree -> "Saved \"$savedName\""
            }
            PdfTextExportOutcome.Success(
                ExportBatchResult(
                    exportedCount = 1,
                    outputNames = listOf(savedName),
                    shareUris = listOfNotNull(uri),
                    message = msg
                )
            )
        } catch (e: Exception) {
            PdfTextExportOutcome.Error(e.localizedMessage ?: "Failed to extract text from PDF.")
        }
    }

    suspend fun exportPlainTextSnippet(
        context: Context,
        text: String,
        suggestedFileName: String,
        destination: ExportDestination
    ): Result<ExportBatchResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(text.isNotBlank()) { "Selected text is empty." }
            val safeName = if (suggestedFileName.endsWith(".txt", ignoreCase = true)) {
                suggestedFileName
            } else {
                "$suggestedFileName.txt"
            }
            val (savedName, uri) = writeBytesToDestination(
                context = context,
                destination = destination,
                fileName = safeName,
                mimeType = "text/plain"
            ) { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            }
            val msg = when (destination) {
                is ExportDestination.ShareOnly -> "Text ready to share"
                is ExportDestination.LocalFolder -> "Saved \"$savedName\" to ${File(destination.folderPath).name}"
                is ExportDestination.SafTree -> "Saved \"$savedName\""
            }
            ExportBatchResult(
                exportedCount = 1,
                outputNames = listOf(savedName),
                shareUris = listOfNotNull(uri),
                message = msg
            )
        }
    }

    private fun decodeOrientedBitmap(path: String, maxDimension: Int = 4096): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        while ((boundsOpts.outWidth / sampleSize) > maxDimension || (boundsOpts.outHeight / sampleSize) > maxDimension) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(path, decodeOpts) ?: return null

        val orientation = try {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return raw
        }

        return try {
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated !== raw) raw.recycle()
            rotated
        } catch (_: Exception) {
            raw
        }
    }

    private fun copyExifSafely(sourcePath: String, destJpegFile: File) {
        try {
            val src = ExifInterface(sourcePath)
            val dst = ExifInterface(destJpegFile.absolutePath)
            val tags = listOf(
                ExifInterface.TAG_DATETIME,
                ExifInterface.TAG_DATETIME_ORIGINAL,
                ExifInterface.TAG_DATETIME_DIGITIZED,
                ExifInterface.TAG_MAKE,
                ExifInterface.TAG_MODEL,
                ExifInterface.TAG_SOFTWARE,
                ExifInterface.TAG_ARTIST,
                ExifInterface.TAG_COPYRIGHT,
                ExifInterface.TAG_IMAGE_DESCRIPTION,
                ExifInterface.TAG_USER_COMMENT,
                ExifInterface.TAG_F_NUMBER,
                ExifInterface.TAG_APERTURE_VALUE,
                ExifInterface.TAG_EXPOSURE_TIME,
                ExifInterface.TAG_ISO_SPEED_RATINGS,
                ExifInterface.TAG_FOCAL_LENGTH,
                ExifInterface.TAG_FLASH,
                ExifInterface.TAG_WHITE_BALANCE,
                ExifInterface.TAG_METERING_MODE,
                ExifInterface.TAG_EXPOSURE_PROGRAM,
                ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
                ExifInterface.TAG_GPS_LATITUDE,
                ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE,
                ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE,
                ExifInterface.TAG_GPS_ALTITUDE_REF,
                ExifInterface.TAG_GPS_TIMESTAMP,
                ExifInterface.TAG_GPS_DATESTAMP
            )
            for (tag in tags) {
                val value = src.getAttribute(tag)
                if (!value.isNullOrEmpty()) {
                    dst.setAttribute(tag, value)
                }
            }
            // Pixel matrix has already been normalized upright
            dst.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            dst.saveAttributes()
        } catch (_: Exception) {
            // Safely ignore if source format (PNG/WebP/BMP) lacks EXIF headers
        }
    }

    suspend fun exportImageConverted(
        context: Context,
        fileItem: FileItem,
        format: ExportImageFormat,
        jpegQuality: Int,
        preserveExif: Boolean,
        destination: ExportDestination
    ): Result<ExportBatchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeOrientedBitmap(fileItem.path)
                ?: throw IllegalStateException("Unable to decode image \"${fileItem.name}\".")
            val baseName = fileItem.name.substringBeforeLast('.').ifBlank { "image" }
            val outName = "$baseName.${format.extension}"
            val safeQuality = jpegQuality.coerceIn(50, 100)

            val tempFile = File(context.cacheDir, "img_export_${System.currentTimeMillis()}.${format.extension}")
            try {
                FileOutputStream(tempFile).use { out ->
                    val compressFormat = if (format == ExportImageFormat.PNG) {
                        Bitmap.CompressFormat.PNG
                    } else {
                        Bitmap.CompressFormat.JPEG
                    }
                    bitmap.compress(
                        compressFormat,
                        if (format == ExportImageFormat.PNG) 100 else safeQuality,
                        out
                    )
                }
                bitmap.recycle()

                if (format == ExportImageFormat.JPEG && preserveExif) {
                    copyExifSafely(fileItem.path, tempFile)
                }

                val (savedName, uri) = writeBytesToDestination(
                    context = context,
                    destination = destination,
                    fileName = outName,
                    mimeType = format.mimeType
                ) { out ->
                    tempFile.inputStream().use { input -> input.copyTo(out) }
                }
                val msg = when (destination) {
                    is ExportDestination.ShareOnly -> "Ready to share $savedName"
                    is ExportDestination.LocalFolder -> "Saved \"$savedName\" to ${File(destination.folderPath).name}"
                    is ExportDestination.SafTree -> "Saved \"$savedName\""
                }
                ExportBatchResult(
                    exportedCount = 1,
                    outputNames = listOf(savedName),
                    shareUris = listOfNotNull(uri),
                    message = msg
                )
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
                try { tempFile.delete() } catch (_: Exception) {}
            }
        }
    }

    suspend fun exportImagesToPdf(
        context: Context,
        files: List<FileItem>,
        pageSizeOption: PdfPageSizeOption,
        destination: ExportDestination,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<ExportBatchResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(files.isNotEmpty()) { "No images selected." }
            val pdfDoc = PdfDocument()
            try {
                files.forEachIndexed { idx, fileItem ->
                    onProgress(idx + 1, files.size)
                    val bmp = decodeOrientedBitmap(fileItem.path, maxDimension = 2600)
                        ?: throw IllegalStateException("Unable to decode \"${fileItem.name}\".")
                    try {
                        val (pageW, pageH) = when (pageSizeOption) {
                            PdfPageSizeOption.FIT_IMAGE -> {
                                val w = bmp.width.coerceIn(300, 2200)
                                val h = (w.toFloat() * bmp.height.toFloat() / bmp.width.toFloat())
                                    .roundToInt()
                                    .coerceIn(300, 3200)
                                w to h
                            }
                            PdfPageSizeOption.A4_PORTRAIT -> 1190 to 1684
                            PdfPageSizeOption.A4_LANDSCAPE -> 1684 to 1190
                        }
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                        val page = pdfDoc.startPage(pageInfo)
                        val canvas: Canvas = page.canvas
                        canvas.drawColor(Color.WHITE)

                        val margin = if (pageSizeOption == PdfPageSizeOption.FIT_IMAGE) 0f else 36f
                        val availW = (pageW - margin * 2f).coerceAtLeast(1f)
                        val availH = (pageH - margin * 2f).coerceAtLeast(1f)
                        val scale = minOf(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                        val drawW = bmp.width * scale
                        val drawH = bmp.height * scale
                        val left = (pageW - drawW) / 2f
                        val top = (pageH - drawH) / 2f
                        val destRect = RectF(left, top, left + drawW, top + drawH)
                        canvas.drawBitmap(bmp, null, destRect, null)
                        pdfDoc.finishPage(page)
                    } finally {
                        bmp.recycle()
                    }
                }

                val baseName = if (files.size == 1) {
                    files.first().name.substringBeforeLast('.').ifBlank { "image" }
                } else {
                    "FILO_Images_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
                }
                val fileName = "$baseName.pdf"
                val (savedName, uri) = writeBytesToDestination(
                    context = context,
                    destination = destination,
                    fileName = fileName,
                    mimeType = "application/pdf"
                ) { out ->
                    pdfDoc.writeTo(out)
                }
                val msg = when (destination) {
                    is ExportDestination.ShareOnly -> "Ready to share $savedName"
                    is ExportDestination.LocalFolder -> "Saved \"$savedName\" to ${File(destination.folderPath).name}"
                    is ExportDestination.SafTree -> "Saved \"$savedName\""
                }
                ExportBatchResult(
                    exportedCount = 1,
                    outputNames = listOf(savedName),
                    shareUris = listOfNotNull(uri),
                    message = msg
                )
            } finally {
                try { pdfDoc.close() } catch (_: Exception) {}
            }
        }
    }

    fun buildImageMetadataText(fileItem: FileItem): String {
        val f = File(fileItem.path)
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeFile(fileItem.path, boundsOpts)
        } catch (_: Exception) {}
        val dims = if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
            "${boundsOpts.outWidth} x ${boundsOpts.outHeight}"
        } else {
            "Unknown"
        }
        val modifiedStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            .format(Date(f.lastModified().takeIf { it > 0L } ?: fileItem.lastModified))
        val ext = fileItem.name.substringAfterLast('.', "Unknown").uppercase(Locale.getDefault())
        val sizeBytes = f.length().takeIf { it > 0L } ?: fileItem.sizeBytes

        return buildString {
            appendLine("FILO Image Details Report")
            appendLine("=========================")
            appendLine("Note: Offline OCR text recognition is not bundled in FILO; this export contains image and EXIF metadata.")
            appendLine()
            appendLine("File Name   : ${fileItem.name}")
            appendLine("Format      : $ext")
            appendLine("Resolution  : $dims")
            appendLine("File Size   : ${formatSize(sizeBytes)} ($sizeBytes bytes)")
            appendLine("Modified    : $modifiedStr")
            appendLine("Path        : ${fileItem.path}")

            try {
                val exif = ExifInterface(fileItem.path)
                val fields = listOf(
                    "Date Taken" to exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                    "Camera Make" to exif.getAttribute(ExifInterface.TAG_MAKE),
                    "Camera Model" to exif.getAttribute(ExifInterface.TAG_MODEL),
                    "Aperture" to exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                    "Exposure" to exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { "${it}s" },
                    "ISO" to exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS),
                    "Focal Length" to exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH),
                    "Software" to exif.getAttribute(ExifInterface.TAG_SOFTWARE),
                    "GPS Lat" to exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE),
                    "GPS Lon" to exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)
                ).filter { !it.second.isNullOrBlank() }

                if (fields.isNotEmpty()) {
                    appendLine()
                    appendLine("EXIF Metadata")
                    appendLine("-------------")
                    for ((label, value) in fields) {
                        appendLine(String.format(Locale.US, "%-13s: %s", label, value))
                    }
                }
            } catch (_: Exception) {
                // Format without EXIF metadata
            }
        }
    }
}
