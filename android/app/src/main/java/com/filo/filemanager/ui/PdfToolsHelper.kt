package com.filo.filemanager.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.os.Environment
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Pure-offline PDF utilities backed by already-bundled pdfbox-android:
 * - Page-by-page text search
 * - Merge multiple PDFs
 * - Split / extract page range (1-based syntax like "1-3,5")
 * - Rotate pages / reorder
 * - Images → PDF
 * - Freehand signature / annotation stamp onto a PDF page
 */
object PdfToolsHelper {

    private fun ensureInit(context: Context) {
        try {
            PDFBoxResourceLoader.init(context.applicationContext)
        } catch (_: Exception) {
        }
    }

    private fun defaultOutputDir(): File {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "FILO_PDF"
        )
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** Returns 0-based page indices whose text contains [query] (case-insensitive). */
    suspend fun searchPdfPages(
        context: Context,
        pdfFile: File,
        query: String,
        maxMatches: Int = 200
    ): List<Int> = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.isEmpty() || !pdfFile.exists()) return@withContext emptyList()
        ensureInit(context)
        val matched = ArrayList<Int>()
        var doc: PDDocument? = null
        try {
            doc = PDDocument.load(pdfFile)
            val total = doc.numberOfPages
            val stripper = PDFTextStripper()
            for (i in 1..total) {
                if (!isActive || matched.size >= maxMatches) break
                stripper.startPage = i
                stripper.endPage = i
                val text = stripper.getText(doc)
                if (text.contains(needle, ignoreCase = true)) {
                    matched.add(i - 1)
                }
            }
        } catch (_: Exception) {
        } finally {
            try { doc?.close() } catch (_: Exception) {}
        }
        matched
    }

    /** Parse 1-based page specification like "1-3, 5, 7-9" into sorted 0-based indices. */
    fun parsePageRanges(spec: String, pageCount: Int): List<Int> {
        if (pageCount <= 0) return emptyList()
        val result = LinkedHashSet<Int>()
        spec.split(',').forEach { part ->
            val token = part.trim()
            if (token.isEmpty()) return@forEach
            if (token.contains('-')) {
                val bounds = token.split('-', limit = 2)
                val start = bounds.getOrNull(0)?.trim()?.toIntOrNull()
                val end = bounds.getOrNull(1)?.trim()?.toIntOrNull()
                if (start != null && end != null) {
                    val lo = minOf(start, end).coerceIn(1, pageCount)
                    val hi = maxOf(start, end).coerceIn(1, pageCount)
                    for (p in lo..hi) result.add(p - 1)
                }
            } else {
                token.toIntOrNull()?.let { p ->
                    if (p in 1..pageCount) result.add(p - 1)
                }
            }
        }
        return result.toList()
    }

    suspend fun extractPages(
        context: Context,
        sourceFile: File,
        zeroBasedPages: List<Int>,
        outputName: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(zeroBasedPages.isNotEmpty()) { "No valid pages selected." }
            ensureInit(context)
            PDDocument.load(sourceFile).use { src ->
                PDDocument().use { dst ->
                    for (idx in zeroBasedPages) {
                        if (idx in 0 until src.numberOfPages) {
                            dst.importPage(src.getPage(idx))
                        }
                    }
                    val base = sourceFile.nameWithoutExtension
                    val out = File(defaultOutputDir(), outputName ?: "${base}_extracted_${System.currentTimeMillis() % 10000}.pdf")
                    dst.save(out)
                    out
                }
            }
        }
    }

    suspend fun rotatePdfPages(
        context: Context,
        sourceFile: File,
        degreesDelta: Int,
        zeroBasedPages: List<Int>? = null // null = all pages
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInit(context)
            PDDocument.load(sourceFile).use { doc ->
                val targets = zeroBasedPages ?: (0 until doc.numberOfPages).toList()
                for (idx in targets) {
                    if (idx in 0 until doc.numberOfPages) {
                        val page = doc.getPage(idx)
                        page.rotation = (page.rotation + degreesDelta) % 360
                    }
                }
                val base = sourceFile.nameWithoutExtension
                val out = File(defaultOutputDir(), "${base}_rotated_${System.currentTimeMillis() % 10000}.pdf")
                doc.save(out)
                out
            }
        }
    }

    suspend fun reorderPdfPages(
        context: Context,
        sourceFile: File,
        newZeroBasedOrder: List<Int>
    ): Result<File> = extractPages(
        context = context,
        sourceFile = sourceFile,
        zeroBasedPages = newZeroBasedOrder,
        outputName = "${sourceFile.nameWithoutExtension}_reordered_${System.currentTimeMillis() % 10000}.pdf"
    )

    suspend fun mergePdfs(
        context: Context,
        firstFile: File,
        additionalUris: List<Uri>
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(additionalUris.isNotEmpty()) { "Pick at least one PDF to merge." }
            ensureInit(context)
            val tempInputs = mutableListOf<File>()
            try {
                val merger = PDFMergerUtility()
                val out = File(defaultOutputDir(), "${firstFile.nameWithoutExtension}_merged_${System.currentTimeMillis() % 10000}.pdf")
                merger.destinationFileName = out.absolutePath
                merger.addSource(firstFile)
                additionalUris.forEachIndexed { idx, uri ->
                    val tmp = File(context.cacheDir, "merge_in_${idx}_${System.currentTimeMillis()}.pdf")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tmp).use { output -> input.copyTo(output) }
                    } ?: error("Could not read selected PDF #$idx")
                    tempInputs.add(tmp)
                    merger.addSource(tmp)
                }
                merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
                out
            } finally {
                tempInputs.forEach { runCatching { it.delete() } }
            }
        }
    }

    suspend fun imagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        outputBaseName: String = "images"
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(imageUris.isNotEmpty()) { "Select at least one image." }
            ensureInit(context)
            PDDocument().use { doc ->
                for (uri in imageUris) {
                    val bitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                        BitmapFactory.decodeStream(input)
                    } ?: continue
                    val pageRect = PDRectangle(bitmap.width.toFloat(), bitmap.height.toFloat())
                    val page = PDPage(pageRect)
                    doc.addPage(page)
                    val pdImage = JPEGFactory.createFromImage(doc, bitmap, 0.88f)
                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImage, 0f, 0f, pageRect.width, pageRect.height)
                    }
                    bitmap.recycle()
                }
                require(doc.numberOfPages > 0) { "No valid images could be decoded." }
                val out = File(defaultOutputDir(), "${outputBaseName}_${System.currentTimeMillis() % 10000}.pdf")
                doc.save(out)
                out
            }
        }
    }

    /** Stamp normalized freehand ink strokes onto [zeroBasedPage] and save a new signed PDF copy. */
    suspend fun stampInkOnPage(
        context: Context,
        sourceFile: File,
        zeroBasedPage: Int,
        strokes: List<List<Pair<Float, Float>>>, // normalized 0..1 coordinates
        colorArgb: Int,
        strokeWidthRatio: Float = 0.008f
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(strokes.isNotEmpty()) { "Draw a signature or highlight first." }
            ensureInit(context)
            PDDocument.load(sourceFile).use { doc ->
                require(zeroBasedPage in 0 until doc.numberOfPages) { "Invalid page." }
                val page = doc.getPage(zeroBasedPage)
                val box = page.mediaBox
                val bmpW = 1000
                val bmpH = ((box.height / box.width.coerceAtLeast(1f)) * bmpW).toInt().coerceIn(400, 1800)
                val overlay = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(overlay)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colorArgb
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    strokeWidth = (bmpW * strokeWidthRatio).coerceAtLeast(4f)
                }
                for (stroke in strokes) {
                    if (stroke.size < 2) continue
                    val path = Path()
                    path.moveTo(stroke[0].first * bmpW, stroke[0].second * bmpH)
                    for (i in 1 until stroke.size) {
                        path.lineTo(stroke[i].first * bmpW, stroke[i].second * bmpH)
                    }
                    canvas.drawPath(path, paint)
                }
                val pdImage = LosslessFactory.createFromImage(doc, overlay)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.drawImage(pdImage, 0f, 0f, box.width, box.height)
                }
                overlay.recycle()
                val out = File(defaultOutputDir(), "${sourceFile.nameWithoutExtension}_signed_${System.currentTimeMillis() % 10000}.pdf")
                doc.save(out)
                out
            }
        }
    }
}
