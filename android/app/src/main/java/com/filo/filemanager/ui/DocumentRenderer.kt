package com.filo.filemanager.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

sealed class DocumentSource {
    data class Pdf(val file: File) : DocumentSource()
    data class Docx(val file: File) : DocumentSource()
    data class Txt(val file: File) : DocumentSource()
    data class Markdown(val file: File) : DocumentSource()
}

data class PdfCharBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val isWhitespaceOnly: Boolean = false
)

interface DocumentRenderer : AutoCloseable {
    val pageCount: Int
    val isPasswordProtected: Boolean get() = false
    val errorMessage: String? get() = null

    suspend fun getPageAspectRatio(pageIndex: Int): Float = 1f / 1.414f
    suspend fun renderPage(pageIndex: Int, width: Int): Bitmap?
}

class NativePdfRenderer(
    private val context: Context,
    private val file: File
) : DocumentRenderer {

    private val lock = Any()
    private val pdfBoxLock = Any()
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var decryptedTempFile: File? = null
    private var unlockedPassword: String? = null
    private var closed = false

    private val aspectRatioCache = ConcurrentHashMap<Int, Float>()
    private val textBoxesCache = ConcurrentHashMap<Int, List<PdfCharBox>>()

    override var isPasswordProtected: Boolean = false
        private set

    override var errorMessage: String? = null
        private set

    init {
        openFile(file)
    }

    private fun openFile(targetFile: File) {
        synchronized(lock) {
            try {
                pdfRenderer?.close()
                fileDescriptor?.close()
                pdfRenderer = null
                fileDescriptor = null
                aspectRatioCache.clear()
                textBoxesCache.clear()

                val pfd = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                fileDescriptor = pfd
                pdfRenderer = renderer
                isPasswordProtected = false
                errorMessage = null
            } catch (e: SecurityException) {
                isPasswordProtected = true
                errorMessage = "This PDF is password protected."
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                if (msg.contains("password", ignoreCase = true) ||
                    msg.contains("cannot create document", ignoreCase = true)
                ) {
                    isPasswordProtected = true
                    errorMessage = "This PDF is password protected."
                } else {
                    errorMessage = e.localizedMessage ?: "Unable to open PDF."
                }
            }
        }
    }

    suspend fun unlockWithPassword(password: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = PDDocument.load(file, password)
            try {
                doc.setAllSecurityToBeRemoved(true)
                val tempFile = File(context.cacheDir, "unlocked_${System.currentTimeMillis()}.pdf")
                doc.save(tempFile)
                synchronized(lock) {
                    decryptedTempFile?.delete()
                    decryptedTempFile = tempFile
                    unlockedPassword = password
                }
                openFile(tempFile)
                if (pdfRenderer == null) {
                    throw IllegalStateException(errorMessage ?: "Failed to open unlocked PDF")
                }
            } finally {
                doc.close()
            }
        }
    }

    private fun loadPdfBoxDocument(): PDDocument? {
        val temp = synchronized(lock) { decryptedTempFile }
        val pwd = synchronized(lock) { unlockedPassword }
        return try {
            when {
                temp != null && temp.exists() -> PDDocument.load(temp)
                pwd != null -> PDDocument.load(file, pwd)
                else -> PDDocument.load(file)
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun extractPageTextBoxes(pageIndex: Int): List<PdfCharBox> = withContext(Dispatchers.IO) {
        textBoxesCache[pageIndex]?.let { return@withContext it }
        if (closed) return@withContext emptyList()
        val boxes = synchronized(pdfBoxLock) {
            if (closed) return@synchronized emptyList()
            val doc = loadPdfBoxDocument() ?: return@synchronized emptyList()
            try {
                if (pageIndex < 0 || pageIndex >= doc.numberOfPages) return@synchronized emptyList()
                val collected = ArrayList<PdfCharBox>(256)
                val stripper = object : PDFTextStripper() {
                    private var lastVisualBox: PdfCharBox? = null

                    override fun writeString(text: String, textPositions: List<TextPosition>) {
                        for (tp in textPositions) {
                            val pageW = tp.pageWidth.takeIf { it > 0f } ?: 1f
                            val pageH = tp.pageHeight.takeIf { it > 0f } ?: 1f
                            val h = tp.heightDir.coerceAtLeast(tp.fontSizeInPt * 0.6f).coerceAtLeast(1f)
                            val left = (tp.xDirAdj / pageW).coerceIn(0f, 1f)
                            val right = ((tp.xDirAdj + tp.widthDirAdj.coerceAtLeast(1f)) / pageW).coerceIn(left, 1f)
                            val top = ((tp.yDirAdj - h * 1.05f) / pageH).coerceIn(0f, 1f)
                            val bottom = ((tp.yDirAdj + h * 0.28f) / pageH).coerceIn(top, 1f)
                            val ch = tp.unicode ?: ""
                            if (ch.isNotEmpty()) {
                                val box = PdfCharBox(
                                    text = ch,
                                    left = left,
                                    top = top,
                                    right = right,
                                    bottom = bottom,
                                    isWhitespaceOnly = ch.isBlank()
                                )
                                collected.add(box)
                                lastVisualBox = box
                            }
                        }
                    }

                    override fun writeWordSeparator() {
                        val prev = lastVisualBox
                        if (prev != null && collected.lastOrNull()?.isWhitespaceOnly != true) {
                            collected.add(
                                PdfCharBox(
                                    text = " ",
                                    left = prev.right,
                                    top = prev.top,
                                    right = prev.right,
                                    bottom = prev.bottom,
                                    isWhitespaceOnly = true
                                )
                            )
                        }
                    }

                    override fun writeLineSeparator() {
                        val prev = lastVisualBox
                        if (prev != null && collected.lastOrNull()?.text != "\n") {
                            collected.add(
                                PdfCharBox(
                                    text = "\n",
                                    left = prev.right,
                                    top = prev.top,
                                    right = prev.right,
                                    bottom = prev.bottom,
                                    isWhitespaceOnly = true
                                )
                            )
                        }
                    }
                }
                stripper.sortByPosition = true
                stripper.startPage = pageIndex + 1
                stripper.endPage = pageIndex + 1
                stripper.getText(doc)
                collected
            } catch (_: Exception) {
                emptyList()
            } finally {
                try { doc.close() } catch (_: Exception) {}
            }
        }
        textBoxesCache[pageIndex] = boxes
        boxes
    }

    suspend fun extractTextForPages(pageIndices: List<Int>): String = withContext(Dispatchers.IO) {
        if (closed || pageIndices.isEmpty()) return@withContext ""
        synchronized(pdfBoxLock) {
            if (closed) return@synchronized ""
            val doc = loadPdfBoxDocument() ?: return@synchronized ""
            try {
                val total = doc.numberOfPages
                val validPages = pageIndices.filter { it in 0 until total }.distinct().sorted()
                if (validPages.isEmpty()) return@synchronized ""

                val sb = StringBuilder()
                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                }

                // Group contiguous page ranges for cleaner PDFBox extraction
                var rangeStart = validPages.first()
                var rangeEnd = rangeStart
                fun flushRange(s: Int, e: Int) {
                    stripper.startPage = s + 1
                    stripper.endPage = e + 1
                    val chunk = stripper.getText(doc)
                    if (chunk.isNotBlank()) {
                        if (sb.isNotEmpty()) sb.append("\n\n")
                        sb.append(chunk.trimEnd())
                    }
                }
                for (i in 1 until validPages.size) {
                    val p = validPages[i]
                    if (p == rangeEnd + 1) {
                        rangeEnd = p
                    } else {
                        flushRange(rangeStart, rangeEnd)
                        rangeStart = p
                        rangeEnd = p
                    }
                }
                flushRange(rangeStart, rangeEnd)
                sb.toString()
            } catch (_: Exception) {
                ""
            } finally {
                try { doc.close() } catch (_: Exception) {}
            }
        }
    }

    override val pageCount: Int
        get() = synchronized(lock) { pdfRenderer?.pageCount ?: 0 }

    override suspend fun getPageAspectRatio(pageIndex: Int): Float = withContext(Dispatchers.IO) {
        aspectRatioCache[pageIndex]?.let { return@withContext it }
        synchronized(lock) {
            if (closed) return@withContext 1f / 1.414f
            val renderer = pdfRenderer ?: return@withContext 1f / 1.414f
            if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withContext 1f / 1.414f
            try {
                renderer.openPage(pageIndex).use { page ->
                    val ratio = if (page.height > 0) {
                        (page.width.toFloat() / page.height.toFloat()).coerceIn(0.3f, 3.0f)
                    } else {
                        1f / 1.414f
                    }
                    aspectRatioCache[pageIndex] = ratio
                    ratio
                }
            } catch (_: Exception) {
                1f / 1.414f
            }
        }
    }

    override suspend fun renderPage(pageIndex: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (closed) return@withContext null
            val renderer = pdfRenderer ?: return@withContext null
            if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withContext null

            val safeWidth = width.coerceIn(120, 3200)
            try {
                renderer.openPage(pageIndex).use { page ->
                    val ratio = if (page.height > 0) {
                        (page.width.toFloat() / page.height.toFloat()).coerceIn(0.3f, 3.0f)
                    } else {
                        1f / 1.414f
                    }
                    aspectRatioCache[pageIndex] = ratio
                    val height = (safeWidth / ratio).toInt().coerceIn(120, 4800)
                    val bitmap = Bitmap.createBitmap(safeWidth, height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            } catch (e: OutOfMemoryError) {
                System.gc()
                null
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            try { pdfRenderer?.close() } catch (_: Exception) {}
            try { fileDescriptor?.close() } catch (_: Exception) {}
            pdfRenderer = null
            fileDescriptor = null
            unlockedPassword = null
            textBoxesCache.clear()
            aspectRatioCache.clear()
            try { decryptedTempFile?.delete() } catch (_: Exception) {}
            decryptedTempFile = null
        }
    }
}

class SyntheticDocumentRenderer(
    private val context: Context,
    private val file: File,
    private val type: DocumentSource
) : DocumentRenderer {

    private val PAGE_ASPECT_RATIO = 1.414f
    private var pages: List<CharSequence> = emptyList()

    private val RENDER_WIDTH = 1200
    private val RENDER_HEIGHT = (RENDER_WIDTH * PAGE_ASPECT_RATIO).toInt()

    private val textPaint = TextPaint().apply {
        isAntiAlias = true
        textSize = 40f
        color = Color.BLACK
        typeface = Typeface.DEFAULT
    }

    private val margin = 80
    private val contentWidth = RENDER_WIDTH - (margin * 2)
    private val contentHeight = RENDER_HEIGHT - (margin * 2)

    init {
        loadAndPaginate()
    }

    private fun loadAndPaginate() {
        val fullText = try {
            when (type) {
                is DocumentSource.Docx -> parseDocx()
                else -> parseText()
            }
        } catch (t: Throwable) {
            "Error loading document: ${t.localizedMessage ?: "Unknown error"}"
        }

        if (fullText.isBlank()) {
            pages = listOf("Empty Document")
            return
        }

        val newPages = mutableListOf<CharSequence>()
        var currentIndex = 0

        while (currentIndex < fullText.length) {
            val staticLayout = StaticLayout.Builder.obtain(fullText, currentIndex, fullText.length, textPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.2f)
                .setIncludePad(false)
                .build()

            var linesToFit = 0
            var currentHeight: Int

            for (i in 0 until staticLayout.lineCount) {
                currentHeight = staticLayout.getLineBottom(i)
                if (currentHeight > contentHeight) {
                    break
                }
                linesToFit = i + 1
            }

            if (linesToFit <= 0) {
                linesToFit = 1
            }

            val endOffset = staticLayout.getLineEnd(linesToFit - 1)
            if (endOffset > currentIndex) {
                newPages.add(fullText.subSequence(currentIndex, endOffset))
                currentIndex = endOffset
            } else {
                val nextAdvance = (currentIndex + 1).coerceAtMost(fullText.length)
                newPages.add(fullText.subSequence(currentIndex, nextAdvance))
                currentIndex = nextAdvance
            }
        }

        pages = if (newPages.isEmpty()) listOf("Empty Document") else newPages
    }

    private fun isBinaryFile(file: File): Boolean {
        val ext = file.extension.lowercase(Locale.getDefault())
        if (ext in setOf("xlsx", "xls", "pptx", "ppt", "doc", "ods", "odp", "zip", "rar", "7z", "tar", "gz", "apk", "exe", "bin", "so", "class")) {
            return true
        }
        return try {
            file.inputStream().use { input ->
                val buffer = ByteArray(512)
                val read = input.read(buffer)
                if (read > 0) {
                    buffer.take(read).any { it == 0.toByte() }
                } else false
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun parseText(): CharSequence {
        if (isBinaryFile(file)) {
            val ext = file.extension.uppercase(Locale.getDefault())
            return "This file ($ext) is a binary document format and cannot be displayed as plain text.\n\nPlease open this file using a compatible app (such as Google Sheets, Microsoft 365, or WPS Office)."
        }
        return try {
            file.readText()
        } catch (e: Exception) {
            "Error reading file: ${e.message}"
        }
    }

    private fun parseDocx(): CharSequence {
        return try {
            java.util.zip.ZipFile(file).use { zip ->
                val entry = zip.getEntry("word/document.xml")
                    ?: return@use "Document structure not recognized (missing word/document.xml)."

                zip.getInputStream(entry).use { inputStream ->
                    val parser = android.util.Xml.newPullParser()
                    parser.setInput(inputStream, "UTF-8")
                    val sb = StringBuilder()
                    var eventType = parser.eventType

                    while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                        val name = parser.name?.substringAfter(':') ?: ""
                        when (eventType) {
                            org.xmlpull.v1.XmlPullParser.START_TAG -> {
                                when (name) {
                                    "t" -> {
                                        val text = try { parser.nextText() } catch (e: Exception) { "" }
                                        sb.append(text)
                                    }
                                    "br", "cr" -> sb.append("\n")
                                    "tab" -> sb.append("\t")
                                }
                            }
                            org.xmlpull.v1.XmlPullParser.END_TAG -> {
                                when (name) {
                                    "p" -> sb.append("\n\n")
                                    "tr" -> sb.append("\n")
                                    "tc" -> sb.append("  |  ")
                                }
                            }
                        }
                        eventType = try { parser.next() } catch (e: Exception) { org.xmlpull.v1.XmlPullParser.END_DOCUMENT }
                    }
                    val cleanText = sb.toString().trim()
                    if (cleanText.isEmpty()) "This document contains no readable text." else cleanText
                }
            }
        } catch (t: Throwable) {
            android.util.Log.e("DocumentRenderer", "Failed to parse DOCX file", t)
            "Unable to parse DOCX: ${t.localizedMessage ?: "Invalid file structure"}"
        }
    }

    override val pageCount: Int
        get() = pages.size

    override suspend fun getPageAspectRatio(pageIndex: Int): Float = 1f / PAGE_ASPECT_RATIO

    override suspend fun renderPage(pageIndex: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex < 0 || pageIndex >= pages.size) return@withContext null

        val text = pages[pageIndex]
        val safeWidth = width.coerceIn(120, 2400)
        val height = (safeWidth * PAGE_ASPECT_RATIO).toInt()
        val bitmap = Bitmap.createBitmap(safeWidth, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val scale = safeWidth.toFloat() / RENDER_WIDTH.toFloat()
        canvas.scale(scale, scale)

        val staticLayout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.2f)
            .setIncludePad(false)
            .build()

        canvas.translate(margin.toFloat(), margin.toFloat())
        staticLayout.draw(canvas)

        bitmap
    }

    override fun close() {}
}
