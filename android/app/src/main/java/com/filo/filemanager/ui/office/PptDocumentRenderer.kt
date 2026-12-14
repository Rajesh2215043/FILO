package com.filo.filemanager.ui.office

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.util.Xml
import com.filo.filemanager.ui.DocumentRenderer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * High-fidelity native Android Canvas renderer for PowerPoint presentations (.pptx, .pptm, .ppt).
 * Supports slide masters/layouts, theme color & font schemes, gradients, shape rotations,
 * connectors, tables, embedded media, text auto-fit overflow prevention, and OLE2 binary .ppt Escher shapes.
 */
class PptDocumentRenderer(
    private val context: Context,
    private val file: File,
    deferInit: Boolean = false
) : DocumentRenderer {

    private companion object {
        const val DEFAULT_SLIDE_W_EMU = 12_192_000L // 16:9 widescreen (13.33 in)
        const val DEFAULT_SLIDE_H_EMU = 6_858_000L  // 16:9 widescreen (7.5 in)
        const val EMU_PER_POINT = 12_700f
        const val DEFAULT_H_INSET_EMU = 91_440L     // 0.1 in
        const val DEFAULT_V_INSET_EMU = 45_720L     // 0.05 in
        const val MAX_IMAGE_DIM_PX = 1600
    }

    private data class RectEmu(val x: Long, val y: Long, val w: Long, val h: Long) {
        val isValid: Boolean get() = w > 0 && h > 0
    }

    private data class GradientSpec(
        val colors: IntArray,
        val positions: FloatArray,
        val angleDeg: Float
    )

    private data class FillSpec(
        val solidColor: Int? = null,
        val gradient: GradientSpec? = null
    )

    private data class ThemeSpec(
        val colors: Map<String, Int>,
        val majorFont: String?,
        val minorFont: String?
    )

    private data class LevelStyleSpec(
        val fontSizePt: Float? = null,
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val colorArgb: Int? = null,
        val alignment: Layout.Alignment? = null,
        val bulletChar: String? = null,
        val bulletNone: Boolean = false,
        val typefaceName: String? = null,
        val spaceBeforePt: Float = 0f,
        val spaceAfterPt: Float = 2f
    )

    private data class MasterTextStyles(
        val titleLevels: Map<Int, LevelStyleSpec> = emptyMap(),
        val bodyLevels: Map<Int, LevelStyleSpec> = emptyMap(),
        val otherLevels: Map<Int, LevelStyleSpec> = emptyMap()
    ) {
        fun resolve(phType: String?, level: Int): LevelStyleSpec? {
            val map = when (phType) {
                "title", "ctrTitle" -> titleLevels
                "body", "subTitle", "obj" -> bodyLevels
                else -> otherLevels
            }
            return map[level] ?: map[0]
        }
    }

    private data class PlaceholderTemplate(
        val bounds: RectEmu,
        val fill: FillSpec? = null,
        val strokeArgb: Int? = null,
        val strokeWidthPt: Float = 0f,
        val geomType: String = "rect",
        val rotDeg: Float = 0f,
        val levelStyles: Map<Int, LevelStyleSpec> = emptyMap()
    )

    private data class BodyProps(
        val lInsEmu: Long = DEFAULT_H_INSET_EMU,
        val rInsEmu: Long = DEFAULT_H_INSET_EMU,
        val tInsEmu: Long = DEFAULT_V_INSET_EMU,
        val bInsEmu: Long = DEFAULT_V_INSET_EMU,
        val verticalAnchor: String = "t", // t, ctr, b
        val fontScale: Float = 1.0f
    )

    private data class TextRunSpec(
        val text: String,
        val fontSizePt: Float,
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val strike: Boolean,
        val colorArgb: Int?,
        val typefaceName: String? = null
    )

    private data class ParagraphSpec(
        val runs: List<TextRunSpec>,
        val alignment: Layout.Alignment,
        val bulletPrefix: String = "",
        val level: Int = 0,
        val spaceBeforePt: Float = 0f,
        val spaceAfterPt: Float = 3f,
        val lineSpacingMult: Float = 1.15f
    )

    private sealed interface SlideElement {
        data class Shape(
            val bounds: RectEmu,
            val fill: FillSpec?,
            val strokeArgb: Int?,
            val strokeWidthPt: Float,
            val geomType: String,
            val rotDeg: Float,
            val flipH: Boolean,
            val flipV: Boolean,
            val bodyProps: BodyProps,
            val paragraphs: List<ParagraphSpec>
        ) : SlideElement

        data class Picture(
            val bounds: RectEmu,
            val zipEntryPath: String,
            val rotDeg: Float = 0f,
            val flipH: Boolean = false,
            val flipV: Boolean = false
        ) : SlideElement

        data class Table(
            val bounds: RectEmu,
            val colWidthsEmu: List<Long>,
            val rows: List<TableRowSpec>
        ) : SlideElement
    }

    private data class TableRowSpec(
        val heightEmu: Long,
        val cells: List<TableCellSpec>
    )

    private data class TableCellSpec(
        val colSpan: Int,
        val rowSpan: Int,
        val vMerged: Boolean,
        val hMerged: Boolean,
        val fillArgb: Int?,
        val borderArgb: Int?,
        val paragraphs: List<ParagraphSpec>
    )

    private data class SlideModel(
        val widthEmu: Long,
        val heightEmu: Long,
        val backgroundFill: FillSpec,
        val backgroundImagePath: String? = null,
        val elements: List<SlideElement>,
        val plainText: String,
        val notesText: String
    )

    private data class MasterOrLayoutData(
        val backgroundFill: FillSpec? = null,
        val backgroundImagePath: String? = null,
        val showMasterSp: Boolean = true,
        val placeholders: Map<String, PlaceholderTemplate> = emptyMap(),
        val decorationElements: List<SlideElement> = emptyList(),
        val textStyles: MasterTextStyles = MasterTextStyles(),
        val clrMap: Map<String, String> = emptyMap()
    )

    private data class LegacyPptSlide(
        val title: String,
        val blocks: List<String>
    )

    private val lock = Any()
    private val inFlightRenders = ConcurrentHashMap<Pair<Int, Int>, CompletableDeferred<Bitmap?>>()
    private var zipFile: ZipFile? = null
    private var slides: List<SlideModel> = emptyList()
    private var legacySlides: List<LegacyPptSlide> = emptyList()
    private var isLegacyBinary = false

    @Volatile
    private var initialized = !deferInit
    @Volatile
    private var closed = false

    override var errorMessage: String? = null
        private set

    init {
        if (!deferInit) {
            parseDocument()
        }
    }

    override suspend fun initialize() = withContext(Dispatchers.IO) {
        if (!initialized && !closed) {
            initialized = true
            parseDocument()
        }
    }

    override val pageCount: Int
        get() = synchronized(lock) {
            if (slides.isNotEmpty()) slides.size else legacySlides.size
        }

    override suspend fun getPageAspectRatio(pageIndex: Int): Float = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (isLegacyBinary) {
                val slide = slides.getOrNull(pageIndex) ?: slides.firstOrNull()
                if (slide != null && slide.widthEmu > 0 && slide.heightEmu > 0) {
                    (slide.widthEmu.toFloat() / slide.heightEmu.toFloat()).coerceIn(0.4f, 3.0f)
                } else {
                    16f / 9f
                }
            } else {
                val slide = slides.getOrNull(pageIndex) ?: slides.firstOrNull()
                if (slide != null && slide.widthEmu > 0 && slide.heightEmu > 0) {
                    (slide.widthEmu.toFloat() / slide.heightEmu.toFloat()).coerceIn(0.4f, 3.0f)
                } else {
                    16f / 9f
                }
            }
        }
    }

    suspend fun extractAllText(): String = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (isLegacyBinary && legacySlides.isNotEmpty() && slides.isEmpty()) {
                legacySlides.mapIndexed { idx, s ->
                    buildString {
                        append("Slide ${idx + 1}")
                        if (s.title.isNotBlank()) append(": ${s.title}")
                        s.blocks.forEach { append("\n").append(it) }
                    }
                }.joinToString("\n\n")
            } else {
                slides.mapIndexed { idx, s ->
                    buildString {
                        append("Slide ${idx + 1}\n")
                        append(s.plainText)
                        if (s.notesText.isNotBlank()) {
                            append("\n[Notes] ").append(s.notesText)
                        }
                    }.trim()
                }.joinToString("\n\n")
            }
        }
    }

    private fun parseDocument() {
        synchronized(lock) {
            if (closed) return
            if (!file.exists() || !file.canRead()) {
                errorMessage = "Presentation file is not accessible."
                return
            }

            try {
                when {
                    Ole2ContainerReader.isOle2Header(file) -> parseLegacyPpt()
                    looksLikeZipFile(file) -> parseZipPresentation()
                    else -> parseTextOrHtmlPresentationFallback()
                }
            } catch (t: Throwable) {
                android.util.Log.e("PptDocumentRenderer", "Failed to parse presentation ${file.name}", t)
                errorMessage = when {
                    t.message?.contains("encrypt", ignoreCase = true) == true ||
                        t.message?.contains("password", ignoreCase = true) == true ->
                        "This presentation is password-protected or encrypted."
                    else -> t.localizedMessage ?: "Unable to open presentation."
                }
            }
        }
    }

    private fun looksLikeZipFile(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val buf = ByteArray(4)
            val n = input.read(buf)
            n >= 4 && buf[0] == 0x50.toByte() && buf[1] == 0x4B.toByte() &&
                ((buf[2] == 0x03.toByte() && buf[3] == 0x04.toByte()) ||
                    (buf[2] == 0x05.toByte() && buf[3] == 0x06.toByte()))
        }
    }.getOrDefault(false)

    private fun parseZipPresentation() {
        val zip = ZipFile(file)
        if (zip.getEntry("EncryptedPackage") != null || zip.getEntry("EncryptionInfo") != null) {
            zip.close()
            errorMessage = "This presentation is password-protected or encrypted."
            return
        }
        if (zip.getEntry("ppt/presentation.xml") == null && zip.getEntry("content.xml") != null) {
            parseOdp(zip)
        } else {
            zip.close()
            parsePptx()
        }
    }

    private fun parseTextOrHtmlPresentationFallback() {
        val rawBytes = file.readBytes()
        if (rawBytes.isEmpty()) {
            errorMessage = "Presentation file is empty."
            return
        }
        val text = when {
            rawBytes.size >= 2 && rawBytes[0] == 0xFF.toByte() && rawBytes[1] == 0xFE.toByte() ->
                String(rawBytes, 2, rawBytes.size - 2, Charsets.UTF_16LE)
            rawBytes.size >= 2 && rawBytes[0] == 0xFE.toByte() && rawBytes[1] == 0xFF.toByte() ->
                String(rawBytes, 2, rawBytes.size - 2, Charsets.UTF_16BE)
            rawBytes.size >= 3 && rawBytes[0] == 0xEF.toByte() && rawBytes[1] == 0xBB.toByte() && rawBytes[2] == 0xBF.toByte() ->
                String(rawBytes, 3, rawBytes.size - 3, Charsets.UTF_8)
            else -> String(rawBytes, Charsets.UTF_8)
        }
        val lower = text.trimStart().lowercase(Locale.US)
        val cleaned = if (lower.contains("<html") || lower.contains("<!doctype") || lower.contains("<body") || lower.contains("<p")) {
            text.replace(Regex("(?is)<style\\b[^>]*>.*?</style>"), " ")
                .replace(Regex("(?is)<script\\b[^>]*>.*?</script>"), " ")
                .replace(Regex("(?i)<(br|p|div|li|h[1-6]|tr)\\b[^>]*>"), "\n")
                .replace(Regex("<[^>]+>"), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
        } else {
            text
        }
        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            errorMessage = "Unsupported or unreadable presentation format."
            return
        }
        isLegacyBinary = true
        legacySlides = lines.chunked(6).mapIndexed { idx, chunk ->
            LegacyPptSlide(
                title = chunk.firstOrNull()?.take(90) ?: "Slide ${idx + 1}",
                blocks = chunk.drop(1).ifEmpty { listOf(chunk.first()) }
            )
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // ODP (OPENDOCUMENT PRESENTATION) PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private fun parseOdp(zip: ZipFile) {
        zipFile = zip
        isLegacyBinary = false
        val contentEntry = zip.getEntry("content.xml")
        if (contentEntry == null) {
            errorMessage = "Missing content.xml in ODP presentation."
            return
        }

        val slideW = DEFAULT_SLIDE_W_EMU
        val slideH = DEFAULT_SLIDE_H_EMU
        val parsedSlides = ArrayList<SlideModel>()

        fun parseDimEmu(raw: String?, fallback: Long): Long {
            if (raw.isNullOrBlank()) return fallback
            val s = raw.trim().lowercase(Locale.US)
            return when {
                s.endsWith("cm") -> (s.removeSuffix("cm").toDoubleOrNull()?.times(360_000.0))?.roundToInt()?.toLong() ?: fallback
                s.endsWith("mm") -> (s.removeSuffix("mm").toDoubleOrNull()?.times(36_000.0))?.roundToInt()?.toLong() ?: fallback
                s.endsWith("in") -> (s.removeSuffix("in").toDoubleOrNull()?.times(914_400.0))?.roundToInt()?.toLong() ?: fallback
                s.endsWith("pt") -> (s.removeSuffix("pt").toDoubleOrNull()?.times(12_700.0))?.roundToInt()?.toLong() ?: fallback
                else -> fallback
            }
        }

        zip.getInputStream(contentEntry).use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(input, "UTF-8")

            var inPage = false
            var inNotes = false
            var inFrame = false
            var frameBounds = RectEmu(720_000L, 720_000L, slideW - 1_440_000L, slideH - 1_440_000L)
            var frameParas = ArrayList<ParagraphSpec>()
            var curElements = ArrayList<SlideElement>()
            var curPlain = StringBuilder()
            var curNotes = StringBuilder()
            var isFirstFrameOnSlide = true

            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        when (tag) {
                            "page" -> {
                                inPage = true
                                inNotes = false
                                isFirstFrameOnSlide = true
                                curElements = ArrayList()
                                curPlain = StringBuilder()
                                curNotes = StringBuilder()
                            }
                            "notes" -> if (inPage) {
                                inNotes = true
                            }
                            "frame" -> if (inPage && !inNotes) {
                                inFrame = true
                                frameBounds = RectEmu(
                                    x = parseDimEmu(attrAnyNs(parser, "x"), 720_000L),
                                    y = parseDimEmu(attrAnyNs(parser, "y"), if (isFirstFrameOnSlide) 450_000L else 1_800_000L),
                                    w = parseDimEmu(attrAnyNs(parser, "width"), slideW - 1_440_000L).coerceAtLeast(180_000L),
                                    h = parseDimEmu(attrAnyNs(parser, "height"), 1_200_000L).coerceAtLeast(120_000L)
                                )
                                frameParas = ArrayList()
                            }
                            "image" -> if (inPage && inFrame && !inNotes) {
                                val href = attrAnyNs(parser, "href")?.removePrefix("./")?.removePrefix("/")
                                if (!href.isNullOrBlank() && zip.getEntry(href) != null) {
                                    curElements.add(
                                        SlideElement.Picture(
                                            bounds = frameBounds,
                                            zipEntryPath = href,
                                            rotDeg = 0f,
                                            flipH = false,
                                            flipV = false
                                        )
                                    )
                                }
                            }
                            "p", "h" -> if (inPage) {
                                val txt = readElementTextRecursive(parser).trim()
                                if (txt.isNotEmpty()) {
                                    if (inNotes) {
                                        if (curNotes.isNotEmpty()) curNotes.append('\n')
                                        curNotes.append(txt)
                                    } else {
                                        if (curPlain.isNotEmpty()) curPlain.append('\n')
                                        curPlain.append(txt)
                                        val isTitle = isFirstFrameOnSlide && frameParas.isEmpty()
                                        val pt = if (isTitle) 28f else 18f
                                        frameParas.add(
                                            ParagraphSpec(
                                                runs = listOf(TextRunSpec(txt, pt, isTitle, false, false, false, null)),
                                                alignment = if (isTitle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (tag) {
                            "frame" -> if (inFrame) {
                                inFrame = false
                                if (frameParas.isNotEmpty()) {
                                    curElements.add(
                                        SlideElement.Shape(
                                            bounds = frameBounds,
                                            fill = null,
                                            strokeArgb = null,
                                            strokeWidthPt = 0f,
                                            geomType = "rect",
                                            rotDeg = 0f,
                                            flipH = false,
                                            flipV = false,
                                            bodyProps = BodyProps(),
                                            paragraphs = frameParas.toList()
                                        )
                                    )
                                    isFirstFrameOnSlide = false
                                }
                            }
                            "notes" -> if (inPage) inNotes = false
                            "page" -> if (inPage) {
                                inPage = false
                                parsedSlides.add(
                                    SlideModel(
                                        widthEmu = slideW,
                                        heightEmu = slideH,
                                        backgroundFill = FillSpec(solidColor = Color.WHITE),
                                        elements = curElements.toList(),
                                        plainText = curPlain.toString().trim(),
                                        notesText = curNotes.toString().trim()
                                    )
                                )
                            }
                        }
                    }
                }
                ev = parser.next()
            }
        }

        if (parsedSlides.isEmpty()) {
            errorMessage = "No slides found in this ODP presentation."
            return
        }
        slides = parsedSlides
    }

    private fun readElementTextRecursive(parser: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (tag) {
                        "s" -> {
                            val c = (attrAnyNs(parser, "c")?.toIntOrNull() ?: 1).coerceIn(1, 20)
                            repeat(c) { sb.append(' ') }
                        }
                        "tab" -> sb.append('\t')
                        "line-break" -> sb.append('\n')
                    }
                }
                XmlPullParser.TEXT -> sb.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> depth--
            }
        }
        return sb.toString()
    }

    // ═══════════════════════════════════════════════════════════════════════
    // PPTX / PPTM (OOXML ZIP) PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private fun parsePptx() {
        val zip = ZipFile(file)
        zipFile = zip
        isLegacyBinary = false

        val baseTheme = parseThemeSpec(zip, "ppt/theme/theme1.xml")
        val (slideW, slideH, slidePaths) = parsePresentationManifest(zip)

        if (slidePaths.isEmpty()) {
            errorMessage = "No slides found in this presentation."
            return
        }

        val layoutCache = HashMap<String, MasterOrLayoutData>()
        val masterCache = HashMap<String, MasterOrLayoutData>()
        val masterThemeCache = HashMap<String, ThemeSpec>()

        val parsedSlides = ArrayList<SlideModel>(slidePaths.size)
        for (slidePath in slidePaths) {
            val slideEntry = zip.getEntry(slidePath) ?: continue
            val rels = parseRelationships(zip, relsPathFor(slidePath))

            val layoutTarget = rels.values.firstOrNull { it.contains("slideLayouts/") }
                ?.let { resolveZipRelative(slidePath, it) }
            val masterTarget = if (layoutTarget != null) {
                val layoutRels = parseRelationships(zip, relsPathFor(layoutTarget))
                layoutRels.values.firstOrNull { it.contains("slideMasters/") }
                    ?.let { resolveZipRelative(layoutTarget, it) }
            } else null

            val effectiveTheme = if (masterTarget != null) {
                masterThemeCache.getOrPut(masterTarget) {
                    val masterRels = parseRelationships(zip, relsPathFor(masterTarget))
                    val themeTarget = masterRels.values.firstOrNull { it.contains("theme/") }
                        ?.let { resolveZipRelative(masterTarget, it) }
                    if (themeTarget != null) parseThemeSpec(zip, themeTarget) else baseTheme
                }
            } else baseTheme

            val masterData = if (masterTarget != null) {
                masterCache.getOrPut(masterTarget) {
                    parseMasterOrLayout(
                        zip = zip,
                        xmlPath = masterTarget,
                        theme = effectiveTheme,
                        parentData = null,
                        slideW = slideW,
                        slideH = slideH
                    )
                }
            } else MasterOrLayoutData()

            val effectiveColors = applyColorMap(effectiveTheme.colors, masterData.clrMap)
            val themeForLayout = effectiveTheme.copy(colors = effectiveColors)

            val layoutData = if (layoutTarget != null) {
                layoutCache.getOrPut(layoutTarget) {
                    parseMasterOrLayout(
                        zip = zip,
                        xmlPath = layoutTarget,
                        theme = themeForLayout,
                        parentData = masterData,
                        slideW = slideW,
                        slideH = slideH
                    )
                }
            } else MasterOrLayoutData()

            // Merge placeholders (master base <- layout overrides)
            val mergedPlaceholders = HashMap<String, PlaceholderTemplate>(masterData.placeholders)
            mergedPlaceholders.putAll(layoutData.placeholders)

            val notesTarget = rels.values.firstOrNull { it.contains("notesSlides/") }
                ?.let { resolveZipRelative(slidePath, it) }
            val notesText = if (notesTarget != null) extractNotesText(zip, notesTarget) else ""

            val slideData = zip.getInputStream(slideEntry).use { input ->
                parseSlideXml(
                    input = input,
                    slidePath = slidePath,
                    slideW = slideW,
                    slideH = slideH,
                    rels = rels,
                    theme = themeForLayout,
                    masterData = masterData,
                    layoutData = layoutData,
                    mergedPlaceholders = mergedPlaceholders
                )
            }
            parsedSlides.add(slideData.copy(notesText = notesText))
        }

        slides = parsedSlides
        if (slides.isEmpty()) {
            errorMessage = "Could not extract slides from this presentation."
        }
    }

    private fun parsePresentationManifest(zip: ZipFile): Triple<Long, Long, List<String>> {
        var slideW = DEFAULT_SLIDE_W_EMU
        var slideH = DEFAULT_SLIDE_H_EMU
        val orderedRIds = ArrayList<String>()

        val presEntry = zip.getEntry("ppt/presentation.xml")
        if (presEntry != null) {
            zip.getInputStream(presEntry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        val tag = parser.name?.substringAfter(':') ?: ""
                        when (tag) {
                            "sldSz" -> {
                                slideW = parser.getAttributeValue(null, "cx")?.toLongOrNull() ?: slideW
                                slideH = parser.getAttributeValue(null, "cy")?.toLongOrNull() ?: slideH
                            }
                            "sldId" -> {
                                val rId = attrAnyNs(parser, "id")
                                if (!rId.isNullOrBlank()) orderedRIds.add(rId)
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
        }

        val presRels = parseRelationships(zip, "ppt/_rels/presentation.xml.rels")
        val resolvedPaths = orderedRIds.mapNotNull { rId ->
            presRels[rId]?.let { resolveZipRelative("ppt/presentation.xml", it) }
        }.filter { zip.getEntry(it) != null }

        if (resolvedPaths.isNotEmpty()) {
            return Triple(slideW, slideH, resolvedPaths)
        }

        val fallback = zip.entries().asSequence()
            .map { it.name }
            .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .sortedWith(compareBy { name ->
                Regex("""slide(\d+)\.xml""").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
            })
            .toList()
        return Triple(slideW, slideH, fallback)
    }

    private fun parseThemeSpec(zip: ZipFile, themePath: String): ThemeSpec {
        val map = HashMap<String, Int>()
        var majorFont: String? = null
        var minorFont: String? = null
        val entry = zip.getEntry(themePath) ?: return ThemeSpec(map, null, null)
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                var inClrScheme = false
                var currentClrKey: String? = null
                var inMajor = false
                var inMinor = false
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> {
                            when {
                                tag == "clrScheme" -> inClrScheme = true
                                inClrScheme && currentClrKey == null && tag in setOf(
                                    "dk1", "lt1", "dk2", "lt2", "accent1", "accent2",
                                    "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink"
                                ) -> currentClrKey = tag
                                currentClrKey != null -> {
                                    val rgb = when (tag) {
                                        "srgbClr" -> parseHexColor(parser.getAttributeValue(null, "val"))
                                        "sysClr" -> parseHexColor(parser.getAttributeValue(null, "lastClr"))
                                        else -> null
                                    }
                                    if (rgb != null) map[currentClrKey!!] = rgb
                                }
                                tag == "majorFont" -> inMajor = true
                                tag == "minorFont" -> inMinor = true
                                tag == "latin" -> {
                                    val tf = parser.getAttributeValue(null, "typeface")?.takeIf { it.isNotBlank() }
                                    if (inMajor && majorFont == null) majorFont = tf
                                    if (inMinor && minorFont == null) minorFont = tf
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (tag) {
                                "clrScheme" -> inClrScheme = false
                                currentClrKey -> currentClrKey = null
                                "majorFont" -> inMajor = false
                                "minorFont" -> inMinor = false
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        map["tx1"] = map["dk1"] ?: Color.BLACK
        map["bg1"] = map["lt1"] ?: Color.WHITE
        map["tx2"] = map["dk2"] ?: Color.DKGRAY
        map["bg2"] = map["lt2"] ?: Color.LTGRAY
        return ThemeSpec(map, majorFont, minorFont)
    }

    private fun applyColorMap(base: Map<String, Int>, clrMap: Map<String, String>): Map<String, Int> {
        if (clrMap.isEmpty()) return base
        val out = HashMap(base)
        clrMap.forEach { (logical, physical) ->
            base[physical]?.let { out[logical] = it }
        }
        return out
    }

    private fun parseRelationships(zip: ZipFile, relsPath: String): Map<String, String> {
        val entry = zip.getEntry(relsPath) ?: return emptyMap()
        val map = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        val tag = parser.name?.substringAfter(':') ?: ""
                        if (tag == "Relationship") {
                            val id = parser.getAttributeValue(null, "Id")
                            val target = parser.getAttributeValue(null, "Target")
                            if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                                map[id] = target
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        return map
    }

    private fun parseMasterOrLayout(
        zip: ZipFile,
        xmlPath: String,
        theme: ThemeSpec,
        parentData: MasterOrLayoutData?,
        slideW: Long,
        slideH: Long
    ): MasterOrLayoutData {
        val entry = zip.getEntry(xmlPath) ?: return MasterOrLayoutData()
        val rels = parseRelationships(zip, relsPathFor(xmlPath))
        var bgFill: FillSpec? = null
        var bgImg: String? = null
        var showMasterSp = true
        val placeholders = HashMap<String, PlaceholderTemplate>()
        val decoElements = ArrayList<SlideElement>()
        var textStyles = parentData?.textStyles ?: MasterTextStyles()
        val clrMap = HashMap<String, String>()

        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        val tag = parser.name?.substringAfter(':') ?: ""
                        when (tag) {
                            "sldLayout", "sldMaster" -> {
                                parser.getAttributeValue(null, "showMasterSp")?.let {
                                    showMasterSp = it != "0" && !it.equals("false", ignoreCase = true)
                                }
                            }
                            "clrMap" -> {
                                for (i in 0 until parser.attributeCount) {
                                    val k = parser.getAttributeName(i)
                                    val v = parser.getAttributeValue(i)
                                    if (!k.isNullOrBlank() && !v.isNullOrBlank()) clrMap[k] = v
                                }
                            }
                            "bg" -> {
                                val (fill, img) = readBgInsideElement(parser, xmlPath, rels, theme.colors)
                                if (fill != null) bgFill = fill
                                if (img != null) bgImg = img
                            }
                            "txStyles" -> {
                                textStyles = parseMasterTxStyles(parser, theme)
                            }
                            "spTree" -> {
                                parseShapeTreeForTemplate(
                                    parser = parser,
                                    endTagName = "spTree",
                                    partPath = xmlPath,
                                    slideW = slideW,
                                    slideH = slideH,
                                    rels = rels,
                                    theme = theme,
                                    outPlaceholders = placeholders,
                                    outDecorations = decoElements
                                )
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
        }

        return MasterOrLayoutData(
            backgroundFill = bgFill,
            backgroundImagePath = bgImg,
            showMasterSp = showMasterSp,
            placeholders = placeholders,
            decorationElements = decoElements,
            textStyles = textStyles,
            clrMap = clrMap
        )
    }

    private fun parseMasterTxStyles(parser: XmlPullParser, theme: ThemeSpec): MasterTextStyles {
        var titleLevels = emptyMap<Int, LevelStyleSpec>()
        var bodyLevels = emptyMap<Int, LevelStyleSpec>()
        var otherLevels = emptyMap<Int, LevelStyleSpec>()
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "titleStyle" -> titleLevels = parseListStyleBlock(parser, "titleStyle", theme)
                        "bodyStyle" -> bodyLevels = parseListStyleBlock(parser, "bodyStyle", theme)
                        "otherStyle" -> otherLevels = parseListStyleBlock(parser, "otherStyle", theme)
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }
        return MasterTextStyles(titleLevels, bodyLevels, otherLevels)
    }

    private fun parseListStyleBlock(parser: XmlPullParser, endTag: String, theme: ThemeSpec): Map<Int, LevelStyleSpec> {
        val levels = HashMap<Int, LevelStyleSpec>()
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val lvlIdx = when {
                        tag == "defPPr" -> 0
                        tag.startsWith("lvl") && tag.endsWith("pPr") ->
                            (tag.removePrefix("lvl").removeSuffix("pPr").toIntOrNull()?.minus(1))?.coerceIn(0, 8)
                        else -> null
                    }
                    if (lvlIdx != null) {
                        levels[lvlIdx] = parseLevelPr(parser, tag, theme)
                    } else {
                        depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == endTag && depth == 1) depth = 0 else depth--
                }
            }
        }
        return levels
    }

    private fun parseLevelPr(parser: XmlPullParser, endTag: String, theme: ThemeSpec): LevelStyleSpec {
        var alignment: Layout.Alignment? = when (parser.getAttributeValue(null, "algn")) {
            "ctr" -> Layout.Alignment.ALIGN_CENTER
            "r" -> Layout.Alignment.ALIGN_OPPOSITE
            "l", "just" -> Layout.Alignment.ALIGN_NORMAL
            else -> null
        }
        var bulletChar: String? = null
        var bulletNone = false
        var fontSizePt: Float? = null
        var bold: Boolean? = null
        var italic: Boolean? = null
        var colorArgb: Int? = null
        var typefaceName: String? = null
        var spcBef = 0f
        var spcAft = 2f

        var inDefRPr = false
        var inSpcBef = false
        var inSpcAft = false
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "buNone" -> { bulletNone = true; bulletChar = null; depth++ }
                        "buChar" -> {
                            bulletNone = false
                            bulletChar = parser.getAttributeValue(null, "char") ?: "•"
                            depth++
                        }
                        "buAutoNum" -> {
                            bulletNone = false
                            bulletChar = "•"
                            depth++
                        }
                        "spcBef" -> { inSpcBef = true; depth++ }
                        "spcAft" -> { inSpcAft = true; depth++ }
                        "spcPts" -> {
                            val pts = (parser.getAttributeValue(null, "val")?.toFloatOrNull() ?: 0f) / 100f
                            if (inSpcBef) spcBef = pts
                            if (inSpcAft) spcAft = pts
                            depth++
                        }
                        "defRPr" -> {
                            inDefRPr = true
                            parser.getAttributeValue(null, "sz")?.toFloatOrNull()?.let {
                                fontSizePt = (it / 100f).coerceIn(6f, 96f)
                            }
                            parser.getAttributeValue(null, "b")?.let { bold = it == "1" || it == "true" }
                            parser.getAttributeValue(null, "i")?.let { italic = it == "1" || it == "true" }
                            depth++
                        }
                        "solidFill" -> {
                            if (inDefRPr) {
                                colorArgb = readColorInsideSolidFill(parser, theme.colors) ?: colorArgb
                            } else {
                                depth++
                            }
                        }
                        "latin" -> {
                            if (inDefRPr) {
                                typefaceName = resolveThemeFontPlaceholder(parser.getAttributeValue(null, "typeface"), theme)
                            }
                            depth++
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "defRPr" -> inDefRPr = false
                        "spcBef" -> inSpcBef = false
                        "spcAft" -> inSpcAft = false
                    }
                    if (tag == endTag && depth == 1) depth = 0 else depth--
                }
            }
        }
        return LevelStyleSpec(
            fontSizePt = fontSizePt,
            bold = bold,
            italic = italic,
            colorArgb = colorArgb,
            alignment = alignment,
            bulletChar = bulletChar,
            bulletNone = bulletNone,
            typefaceName = typefaceName,
            spaceBeforePt = spcBef,
            spaceAfterPt = spcAft
        )
    }

    private fun parseShapeTreeForTemplate(
        parser: XmlPullParser,
        endTagName: String,
        partPath: String,
        slideW: Long,
        slideH: Long,
        rels: Map<String, String>,
        theme: ThemeSpec,
        outPlaceholders: MutableMap<String, PlaceholderTemplate>,
        outDecorations: MutableList<SlideElement>
    ) {
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "sp", "cxnSp" -> {
                            val parsed = parseShapeRaw(
                                parser = parser,
                                endTagName = tag,
                                theme = theme,
                                placeholders = emptyMap(),
                                masterStyles = MasterTextStyles(),
                                slideW = slideW,
                                slideH = slideH,
                                textCollector = StringBuilder(),
                                collectPlaceholderTemplate = true
                            )
                            if (parsed.phType != null || parsed.phIdx != null) {
                                val tmpl = PlaceholderTemplate(
                                    bounds = parsed.bounds,
                                    fill = parsed.fill,
                                    strokeArgb = parsed.strokeArgb,
                                    strokeWidthPt = parsed.strokeWidthPt,
                                    geomType = parsed.geomType,
                                    rotDeg = parsed.rotDeg,
                                    levelStyles = parsed.localListStyles
                                )
                                if (!parsed.phType.isNullOrBlank()) outPlaceholders["type:${parsed.phType}"] = tmpl
                                if (!parsed.phIdx.isNullOrBlank()) outPlaceholders["idx:${parsed.phIdx}"] = tmpl
                            } else if (parsed.shape != null) {
                                // Non-placeholder decoration (e.g., master header bar, footer accent, decorative shape)
                                outDecorations.add(parsed.shape)
                            }
                        }
                        "pic" -> {
                            val pic = parsePicture(parser, partPath, rels)
                            if (pic != null) outDecorations.add(pic)
                        }
                        "grpSp" -> {
                            parseGroupShape(
                                parser = parser,
                                slidePath = partPath,
                                slideW = slideW,
                                slideH = slideH,
                                rels = rels,
                                theme = theme,
                                placeholders = emptyMap(),
                                masterStyles = MasterTextStyles(),
                                outElements = outDecorations,
                                textCollector = StringBuilder(),
                                parentSrc = null,
                                parentDst = null
                            )
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == endTagName && depth == 1) depth = 0 else depth--
                }
            }
        }
    }

    private fun extractNotesText(zip: ZipFile, notesPath: String): String {
        val entry = zip.getEntry(notesPath) ?: return ""
        return runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                val sb = StringBuilder()
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    if (ev == XmlPullParser.START_TAG && tag == "t") {
                        val txt = runCatching { parser.nextText() }.getOrDefault("")
                        if (txt.isNotBlank() && txt.toIntOrNull() == null) {
                            if (sb.isNotEmpty()) sb.append(" ")
                            sb.append(txt.trim())
                        }
                    }
                    ev = parser.next()
                }
                sb.toString().trim()
            }
        }.getOrDefault("")
    }

    private fun parseSlideXml(
        input: java.io.InputStream,
        slidePath: String,
        slideW: Long,
        slideH: Long,
        rels: Map<String, String>,
        theme: ThemeSpec,
        masterData: MasterOrLayoutData,
        layoutData: MasterOrLayoutData,
        mergedPlaceholders: Map<String, PlaceholderTemplate>
    ): SlideModel {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")

        var showMasterSpOnSlide = true
        var slideBgFill: FillSpec? = null
        var slideBgImg: String? = null
        val slideElements = ArrayList<SlideElement>()
        val textCollector = StringBuilder()
        var clrMapOverride: Map<String, String>? = null

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val tag = parser.name?.substringAfter(':') ?: ""
                when (tag) {
                    "sld" -> {
                        parser.getAttributeValue(null, "showMasterSp")?.let {
                            showMasterSpOnSlide = it != "0" && !it.equals("false", ignoreCase = true)
                        }
                    }
                    "clrMapOvr" -> {
                        val map = HashMap<String, String>()
                        var d = 1
                        while (d > 0) {
                            val nev = parser.next()
                            if (nev == XmlPullParser.END_DOCUMENT) break
                            val ntag = parser.name?.substringAfter(':') ?: ""
                            if (nev == XmlPullParser.START_TAG) {
                                d++
                                if (ntag == "overrideClrMapping") {
                                    for (i in 0 until parser.attributeCount) {
                                        val k = parser.getAttributeName(i)
                                        val v = parser.getAttributeValue(i)
                                        if (!k.isNullOrBlank() && !v.isNullOrBlank()) map[k] = v
                                    }
                                }
                            } else if (nev == XmlPullParser.END_TAG) d--
                        }
                        if (map.isNotEmpty()) clrMapOverride = map
                    }
                    "bg" -> {
                        val resolvedColors = if (clrMapOverride != null) applyColorMap(theme.colors, clrMapOverride!!) else theme.colors
                        val (fill, img) = readBgInsideElement(parser, slidePath, rels, resolvedColors)
                        if (fill != null) slideBgFill = fill
                        if (img != null) slideBgImg = img
                    }
                    "spTree" -> {
                        val effectiveTheme = if (clrMapOverride != null) {
                            theme.copy(colors = applyColorMap(theme.colors, clrMapOverride!!))
                        } else theme
                        parseShapeTree(
                            parser = parser,
                            endTagName = "spTree",
                            slidePath = slidePath,
                            slideW = slideW,
                            slideH = slideH,
                            rels = rels,
                            theme = effectiveTheme,
                            placeholders = mergedPlaceholders,
                            masterStyles = masterData.textStyles,
                            outElements = slideElements,
                            textCollector = textCollector,
                            groupSrc = null,
                            groupDst = null
                        )
                    }
                }
            }
            ev = parser.next()
        }

        val combinedElements = ArrayList<SlideElement>()
        if (showMasterSpOnSlide && layoutData.showMasterSp) {
            combinedElements.addAll(masterData.decorationElements)
        }
        if (showMasterSpOnSlide) {
            combinedElements.addAll(layoutData.decorationElements)
        }
        combinedElements.addAll(slideElements)

        val bgFill = slideBgFill ?: layoutData.backgroundFill ?: masterData.backgroundFill ?: FillSpec(solidColor = Color.WHITE)
        val bgImg = slideBgImg ?: layoutData.backgroundImagePath ?: masterData.backgroundImagePath

        if (combinedElements.isEmpty() && textCollector.isNotBlank()) {
            val padX = (slideW * 0.07).toLong()
            val padY = (slideH * 0.1).toLong()
            combinedElements.add(
                SlideElement.Shape(
                    bounds = RectEmu(padX, padY, slideW - padX * 2, slideH - padY * 2),
                    fill = null,
                    strokeArgb = null,
                    strokeWidthPt = 0f,
                    geomType = "rect",
                    rotDeg = 0f,
                    flipH = false,
                    flipV = false,
                    bodyProps = BodyProps(),
                    paragraphs = textCollector.toString().lines().map { line ->
                        ParagraphSpec(
                            runs = listOf(TextRunSpec(line, 22f, false, false, false, false, null)),
                            alignment = Layout.Alignment.ALIGN_NORMAL
                        )
                    }
                )
            )
        }

        return SlideModel(
            widthEmu = slideW,
            heightEmu = slideH,
            backgroundFill = bgFill,
            backgroundImagePath = bgImg,
            elements = combinedElements,
            plainText = textCollector.toString().trim(),
            notesText = ""
        )
    }

    private fun readBgInsideElement(
        parser: XmlPullParser,
        partPath: String,
        rels: Map<String, String>,
        themeColors: Map<String, Int>
    ): Pair<FillSpec?, String?> {
        var depth = 1
        var fill: FillSpec? = null
        var imgPath: String? = null
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "solidFill" -> {
                            val c = readColorInsideSolidFill(parser, themeColors)
                            if (c != null && fill == null) fill = FillSpec(solidColor = c)
                        }
                        "gradFill" -> {
                            val g = readGradientInsideGradFill(parser, themeColors)
                            if (g != null && fill == null) fill = FillSpec(gradient = g)
                        }
                        "blip" -> {
                            val embedId = attrAnyNs(parser, "embed") ?: attrAnyNs(parser, "link")
                            if (embedId != null) {
                                rels[embedId]?.let { imgPath = resolveZipRelative(partPath, it) }
                            }
                            depth++
                        }
                        "bgRef" -> {
                            val refColor = readColorInsideSolidFill(parser, themeColors)
                            if (refColor != null && fill == null) fill = FillSpec(solidColor = refColor)
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }
        return fill to imgPath
    }

    private fun readColorInsideSolidFill(parser: XmlPullParser, themeColors: Map<String, Int>): Int? {
        var depth = 1
        var baseColor: Int? = null
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (tag) {
                        "srgbClr" -> if (baseColor == null) {
                            baseColor = parseHexColor(parser.getAttributeValue(null, "val"))
                        }
                        "schemeClr" -> if (baseColor == null) {
                            baseColor = themeColors[parser.getAttributeValue(null, "val")]
                        }
                        "lumMod" -> {
                            val pct = (parser.getAttributeValue(null, "val")?.toIntOrNull() ?: 100_000) / 100_000f
                            baseColor = baseColor?.let { applyLumMod(it, pct) }
                        }
                        "lumOff" -> {
                            val pct = (parser.getAttributeValue(null, "val")?.toIntOrNull() ?: 0) / 100_000f
                            baseColor = baseColor?.let { applyLumOff(it, pct) }
                        }
                        "tint" -> {
                            val pct = (parser.getAttributeValue(null, "val")?.toIntOrNull() ?: 100_000) / 100_000f
                            baseColor = baseColor?.let { applyTint(it, pct) }
                        }
                        "shade" -> {
                            val pct = (parser.getAttributeValue(null, "val")?.toIntOrNull() ?: 100_000) / 100_000f
                            baseColor = baseColor?.let { applyShade(it, pct) }
                        }
                        "alpha" -> {
                            val pct = (parser.getAttributeValue(null, "val")?.toIntOrNull() ?: 100_000) / 100_000f
                            baseColor = baseColor?.let { c ->
                                Color.argb((255f * pct).roundToInt().coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }
        return baseColor
    }

    private fun readGradientInsideGradFill(parser: XmlPullParser, themeColors: Map<String, Int>): GradientSpec? {
        val stops = ArrayList<Pair<Float, Int>>()
        var angleDeg = 90f
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "gs" -> {
                            val pos = (parser.getAttributeValue(null, "pos")?.toFloatOrNull() ?: 0f) / 100_000f
                            val col = readColorInsideSolidFill(parser, themeColors)
                            if (col != null) stops.add(pos.coerceIn(0f, 1f) to col)
                        }
                        "lin" -> {
                            val ang = parser.getAttributeValue(null, "ang")?.toFloatOrNull()
                            if (ang != null) angleDeg = ang / 60_000f
                            depth++
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }
        if (stops.size < 2) return null
        val sorted = stops.sortedBy { it.first }
        return GradientSpec(
            colors = sorted.map { it.second }.toIntArray(),
            positions = sorted.map { it.first }.toFloatArray(),
            angleDeg = angleDeg
        )
    }

    private fun parseShapeTree(
        parser: XmlPullParser,
        endTagName: String,
        slidePath: String,
        slideW: Long,
        slideH: Long,
        rels: Map<String, String>,
        theme: ThemeSpec,
        placeholders: Map<String, PlaceholderTemplate>,
        masterStyles: MasterTextStyles,
        outElements: MutableList<SlideElement>,
        textCollector: StringBuilder,
        groupSrc: RectEmu?,
        groupDst: RectEmu?
    ) {
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "sp", "cxnSp" -> {
                            val shape = parseShapeRaw(
                                parser = parser,
                                endTagName = tag,
                                theme = theme,
                                placeholders = placeholders,
                                masterStyles = masterStyles,
                                slideW = slideW,
                                slideH = slideH,
                                textCollector = textCollector,
                                collectPlaceholderTemplate = false
                            ).shape
                            if (shape != null) {
                                val mapped = mapGroupBounds(shape.bounds, groupSrc, groupDst)
                                outElements.add(shape.copy(bounds = mapped))
                            }
                        }
                        "pic" -> {
                            val pic = parsePicture(parser, slidePath, rels)
                            if (pic != null) {
                                val mapped = mapGroupBounds(pic.bounds, groupSrc, groupDst)
                                outElements.add(pic.copy(bounds = mapped))
                            }
                        }
                        "graphicFrame" -> {
                            val tbl = parseGraphicFrameTable(parser, theme, textCollector)
                            if (tbl != null) {
                                val mapped = mapGroupBounds(tbl.bounds, groupSrc, groupDst)
                                outElements.add(tbl.copy(bounds = mapped))
                            }
                        }
                        "grpSp" -> {
                            parseGroupShape(
                                parser = parser,
                                slidePath = slidePath,
                                slideW = slideW,
                                slideH = slideH,
                                rels = rels,
                                theme = theme,
                                placeholders = placeholders,
                                masterStyles = masterStyles,
                                outElements = outElements,
                                textCollector = textCollector,
                                parentSrc = groupSrc,
                                parentDst = groupDst
                            )
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == endTagName && depth == 1) depth = 0 else depth--
                }
            }
        }
    }

    private fun parseGroupShape(
        parser: XmlPullParser,
        slidePath: String,
        slideW: Long,
        slideH: Long,
        rels: Map<String, String>,
        theme: ThemeSpec,
        placeholders: Map<String, PlaceholderTemplate>,
        masterStyles: MasterTextStyles,
        outElements: MutableList<SlideElement>,
        textCollector: StringBuilder,
        parentSrc: RectEmu?,
        parentDst: RectEmu?
    ) {
        var dst = RectEmu(0, 0, 0, 0)
        var src = RectEmu(0, 0, 0, 0)
        var inGrpSpPr = false
        var inXfrm = false
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "grpSpPr" -> { inGrpSpPr = true; depth++ }
                        "xfrm" -> { if (inGrpSpPr) inXfrm = true; depth++ }
                        "off" -> {
                            if (inXfrm) {
                                dst = dst.copy(
                                    x = parser.getAttributeValue(null, "x")?.toLongOrNull() ?: dst.x,
                                    y = parser.getAttributeValue(null, "y")?.toLongOrNull() ?: dst.y
                                )
                            }
                            depth++
                        }
                        "ext" -> {
                            if (inXfrm) {
                                dst = dst.copy(
                                    w = parser.getAttributeValue(null, "cx")?.toLongOrNull() ?: dst.w,
                                    h = parser.getAttributeValue(null, "cy")?.toLongOrNull() ?: dst.h
                                )
                            }
                            depth++
                        }
                        "chOff" -> {
                            if (inXfrm) {
                                src = src.copy(
                                    x = parser.getAttributeValue(null, "x")?.toLongOrNull() ?: src.x,
                                    y = parser.getAttributeValue(null, "y")?.toLongOrNull() ?: src.y
                                )
                            }
                            depth++
                        }
                        "chExt" -> {
                            if (inXfrm) {
                                src = src.copy(
                                    w = parser.getAttributeValue(null, "cx")?.toLongOrNull() ?: src.w,
                                    h = parser.getAttributeValue(null, "cy")?.toLongOrNull() ?: src.h
                                )
                            }
                            depth++
                        }
                        "sp", "cxnSp" -> {
                            val effectiveDst = if (dst.isValid) mapGroupBounds(dst, parentSrc, parentDst) else parentDst
                            val effectiveSrc = if (src.isValid) src else parentSrc
                            val shape = parseShapeRaw(
                                parser, tag, theme, placeholders, masterStyles, slideW, slideH, textCollector, false
                            ).shape
                            if (shape != null) {
                                outElements.add(shape.copy(bounds = mapGroupBounds(shape.bounds, effectiveSrc, effectiveDst)))
                            }
                        }
                        "pic" -> {
                            val effectiveDst = if (dst.isValid) mapGroupBounds(dst, parentSrc, parentDst) else parentDst
                            val effectiveSrc = if (src.isValid) src else parentSrc
                            val pic = parsePicture(parser, slidePath, rels)
                            if (pic != null) {
                                outElements.add(pic.copy(bounds = mapGroupBounds(pic.bounds, effectiveSrc, effectiveDst)))
                            }
                        }
                        "graphicFrame" -> {
                            val effectiveDst = if (dst.isValid) mapGroupBounds(dst, parentSrc, parentDst) else parentDst
                            val effectiveSrc = if (src.isValid) src else parentSrc
                            val tbl = parseGraphicFrameTable(parser, theme, textCollector)
                            if (tbl != null) {
                                outElements.add(tbl.copy(bounds = mapGroupBounds(tbl.bounds, effectiveSrc, effectiveDst)))
                            }
                        }
                        "grpSp" -> {
                            val effectiveDst = if (dst.isValid) mapGroupBounds(dst, parentSrc, parentDst) else parentDst
                            val effectiveSrc = if (src.isValid) src else parentSrc
                            parseGroupShape(
                                parser, slidePath, slideW, slideH, rels, theme, placeholders, masterStyles,
                                outElements, textCollector, effectiveSrc, effectiveDst
                            )
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == "xfrm") inXfrm = false
                    if (tag == "grpSpPr") inGrpSpPr = false
                    depth--
                }
            }
        }
    }

    private data class ParsedShapeResult(
        val shape: SlideElement.Shape?,
        val bounds: RectEmu,
        val phType: String?,
        val phIdx: String?,
        val fill: FillSpec?,
        val strokeArgb: Int?,
        val strokeWidthPt: Float,
        val geomType: String,
        val rotDeg: Float,
        val localListStyles: Map<Int, LevelStyleSpec>
    )

    private fun parseShapeRaw(
        parser: XmlPullParser,
        endTagName: String,
        theme: ThemeSpec,
        placeholders: Map<String, PlaceholderTemplate>,
        masterStyles: MasterTextStyles,
        slideW: Long,
        slideH: Long,
        textCollector: StringBuilder,
        collectPlaceholderTemplate: Boolean
    ): ParsedShapeResult {
        var bounds = RectEmu(0, 0, 0, 0)
        var phType: String? = null
        var phIdx: String? = null
        var fill: FillSpec? = null
        var hasExplicitNoFill = false
        var strokeArgb: Int? = null
        var hasExplicitNoStroke = false
        var strokeWidthPt = 1f
        var geomType = if (endTagName == "cxnSp") "line" else "rect"
        var rotDeg = 0f
        var flipH = false
        var flipV = false
        var bodyProps = BodyProps()
        val localListStyles = HashMap<Int, LevelStyleSpec>()
        val paragraphs = ArrayList<ParagraphSpec>()

        var inSpPr = false
        var inXfrm = false
        var inLn = false
        var inTxBody = false
        var inStyle = false
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "ph" -> {
                            phType = parser.getAttributeValue(null, "type") ?: phType
                            phIdx = parser.getAttributeValue(null, "idx") ?: phIdx
                            depth++
                        }
                        "spPr" -> { inSpPr = true; depth++ }
                        "style" -> { inStyle = true; depth++ }
                        "xfrm" -> {
                            if (inSpPr) {
                                inXfrm = true
                                parser.getAttributeValue(null, "rot")?.toFloatOrNull()?.let {
                                    rotDeg = it / 60_000f
                                }
                                flipH = parser.getAttributeValue(null, "flipH") == "1"
                                flipV = parser.getAttributeValue(null, "flipV") == "1"
                            }
                            depth++
                        }
                        "off" -> {
                            if (inXfrm) {
                                bounds = bounds.copy(
                                    x = parser.getAttributeValue(null, "x")?.toLongOrNull() ?: bounds.x,
                                    y = parser.getAttributeValue(null, "y")?.toLongOrNull() ?: bounds.y
                                )
                            }
                            depth++
                        }
                        "ext" -> {
                            if (inXfrm) {
                                bounds = bounds.copy(
                                    w = parser.getAttributeValue(null, "cx")?.toLongOrNull() ?: bounds.w,
                                    h = parser.getAttributeValue(null, "cy")?.toLongOrNull() ?: bounds.h
                                )
                            }
                            depth++
                        }
                        "prstGeom" -> {
                            if (inSpPr) {
                                geomType = parser.getAttributeValue(null, "prst") ?: geomType
                            }
                            depth++
                        }
                        "ln" -> {
                            if (inSpPr) {
                                inLn = true
                                val wEmu = parser.getAttributeValue(null, "w")?.toLongOrNull() ?: 12_700L
                                strokeWidthPt = (wEmu / EMU_PER_POINT).coerceIn(0.5f, 10f)
                            }
                            depth++
                        }
                        "noFill" -> {
                            if (inSpPr && !inLn) { fill = null; hasExplicitNoFill = true }
                            if (inSpPr && inLn) { strokeArgb = null; hasExplicitNoStroke = true }
                            depth++
                        }
                        "solidFill" -> {
                            if (inSpPr) {
                                val c = readColorInsideSolidFill(parser, theme.colors)
                                if (inLn) {
                                    if (c != null) strokeArgb = c
                                } else {
                                    if (c != null && fill == null) fill = FillSpec(solidColor = c)
                                }
                            } else {
                                depth++
                            }
                        }
                        "gradFill" -> {
                            if (inSpPr && !inLn) {
                                val g = readGradientInsideGradFill(parser, theme.colors)
                                if (g != null && fill == null) fill = FillSpec(gradient = g)
                            } else {
                                depth++
                            }
                        }
                        "fillRef" -> {
                            if (inStyle && !hasExplicitNoFill && fill == null) {
                                val idx = parser.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                                val c = readColorInsideSolidFill(parser, theme.colors)
                                if (idx > 0 && c != null) fill = FillSpec(solidColor = c)
                            } else {
                                depth++
                            }
                        }
                        "lnRef" -> {
                            if (inStyle && !hasExplicitNoStroke && strokeArgb == null) {
                                val idx = parser.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                                val c = readColorInsideSolidFill(parser, theme.colors)
                                if (idx > 0 && c != null) strokeArgb = c
                            } else {
                                depth++
                            }
                        }
                        "txBody" -> { inTxBody = true; depth++ }
                        "bodyPr" -> {
                            if (inTxBody) {
                                val l = parser.getAttributeValue(null, "lIns")?.toLongOrNull() ?: DEFAULT_H_INSET_EMU
                                val r = parser.getAttributeValue(null, "rIns")?.toLongOrNull() ?: DEFAULT_H_INSET_EMU
                                val t = parser.getAttributeValue(null, "tIns")?.toLongOrNull() ?: DEFAULT_V_INSET_EMU
                                val b = parser.getAttributeValue(null, "bIns")?.toLongOrNull() ?: DEFAULT_V_INSET_EMU
                                val anc = parser.getAttributeValue(null, "anchor") ?: "t"
                                bodyProps = bodyProps.copy(lInsEmu = l, rInsEmu = r, tInsEmu = t, bInsEmu = b, verticalAnchor = anc)
                            }
                            depth++
                        }
                        "normAutofit" -> {
                            if (inTxBody) {
                                val fs = (parser.getAttributeValue(null, "fontScale")?.toFloatOrNull() ?: 100_000f) / 100_000f
                                bodyProps = bodyProps.copy(fontScale = fs.coerceIn(0.45f, 1.0f))
                            }
                            depth++
                        }
                        "lstStyle" -> {
                            if (inTxBody) {
                                localListStyles.putAll(parseListStyleBlock(parser, "lstStyle", theme))
                            } else {
                                depth++
                            }
                        }
                        "p" -> {
                            if (inTxBody) {
                                val tmpl = (phType?.let { placeholders["type:$it"] } ?: phIdx?.let { placeholders["idx:$it"] })
                                val isTitle = phType == "title" || phType == "ctrTitle"
                                val defaultPt = when (phType) {
                                    "title", "ctrTitle" -> 36f
                                    "subTitle" -> 22f
                                    "ftr", "sldNum", "dt" -> 12f
                                    else -> 18f
                                }
                                val para = parseParagraph(
                                    parser = parser,
                                    theme = theme,
                                    defaultPt = defaultPt,
                                    defaultBold = isTitle,
                                    phType = phType,
                                    localListStyles = localListStyles,
                                    templateStyles = tmpl?.levelStyles ?: emptyMap(),
                                    masterStyles = masterStyles,
                                    fontScale = bodyProps.fontScale
                                )
                                if (para != null) {
                                    paragraphs.add(para)
                                    val lineStr = para.runs.joinToString("") { it.text }.trim()
                                    if (lineStr.isNotEmpty()) {
                                        if (textCollector.isNotEmpty()) textCollector.append("\n")
                                        textCollector.append(para.bulletPrefix).append(lineStr)
                                    }
                                }
                            } else {
                                depth++
                            }
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "ln" -> inLn = false
                        "xfrm" -> inXfrm = false
                        "spPr" -> inSpPr = false
                        "style" -> inStyle = false
                        "txBody" -> inTxBody = false
                    }
                    if (tag == endTagName && depth == 1) depth = 0 else depth--
                }
            }
        }

        val tmpl = phType?.let { placeholders["type:$it"] } ?: phIdx?.let { placeholders["idx:$it"] }
        if (!bounds.isValid) {
            bounds = tmpl?.bounds ?: if (!collectPlaceholderTemplate && paragraphs.isNotEmpty()) {
                when (phType) {
                    "title", "ctrTitle" -> RectEmu((slideW * 0.06).toLong(), (slideH * 0.06).toLong(), (slideW * 0.88).toLong(), (slideH * 0.16).toLong())
                    "subTitle" -> RectEmu((slideW * 0.08).toLong(), (slideH * 0.26).toLong(), (slideW * 0.84).toLong(), (slideH * 0.18).toLong())
                    else -> RectEmu((slideW * 0.07).toLong(), (slideH * 0.24).toLong(), (slideW * 0.86).toLong(), (slideH * 0.66).toLong())
                }
            } else RectEmu(0, 0, 0, 0)
        }
        val effectiveFill = if (hasExplicitNoFill) null else (fill ?: tmpl?.fill)
        val effectiveStroke = if (hasExplicitNoStroke) null else (strokeArgb ?: tmpl?.strokeArgb)
        val effectiveGeom = if (geomType == "rect" && tmpl != null) tmpl.geomType else geomType
        val effectiveRot = if (rotDeg == 0f && tmpl != null) tmpl.rotDeg else rotDeg

        val shapeObj = if (bounds.isValid && (effectiveFill != null || effectiveStroke != null || paragraphs.isNotEmpty())) {
            SlideElement.Shape(
                bounds = bounds,
                fill = effectiveFill,
                strokeArgb = effectiveStroke,
                strokeWidthPt = strokeWidthPt,
                geomType = effectiveGeom,
                rotDeg = effectiveRot,
                flipH = flipH,
                flipV = flipV,
                bodyProps = bodyProps,
                paragraphs = paragraphs
            )
        } else null

        return ParsedShapeResult(
            shape = shapeObj,
            bounds = bounds,
            phType = phType,
            phIdx = phIdx,
            fill = effectiveFill,
            strokeArgb = effectiveStroke,
            strokeWidthPt = strokeWidthPt,
            geomType = effectiveGeom,
            rotDeg = effectiveRot,
            localListStyles = localListStyles
        )
    }

    private fun parseParagraph(
        parser: XmlPullParser,
        theme: ThemeSpec,
        defaultPt: Float,
        defaultBold: Boolean,
        phType: String?,
        localListStyles: Map<Int, LevelStyleSpec>,
        templateStyles: Map<Int, LevelStyleSpec>,
        masterStyles: MasterTextStyles,
        fontScale: Float
    ): ParagraphSpec? {
        var lvl = 0
        var align: Layout.Alignment? = null
        var bulletPrefix: String? = null
        var spcBef = 0f
        var spcAft = 3f
        var lnSpcMult = 1.15f

        val runs = ArrayList<TextRunSpec>()
        var inPPr = false
        var inR = false
        var inFld = false
        var inRPr = false
        var inSpcBef = false
        var inSpcAft = false
        var inLnSpc = false

        var curSizePt: Float? = null
        var curBold: Boolean? = null
        var curItalic: Boolean? = null
        var curUnderline = false
        var curStrike = false
        var curColor: Int? = null
        var curTypeface: String? = null
        var depth = 1

        fun levelSpec(): LevelStyleSpec {
            val m = masterStyles.resolve(phType, lvl)
            val t = templateStyles[lvl] ?: templateStyles[0]
            val l = localListStyles[lvl] ?: localListStyles[0]
            return LevelStyleSpec(
                fontSizePt = l?.fontSizePt ?: t?.fontSizePt ?: m?.fontSizePt,
                bold = l?.bold ?: t?.bold ?: m?.bold,
                italic = l?.italic ?: t?.italic ?: m?.italic,
                colorArgb = l?.colorArgb ?: t?.colorArgb ?: m?.colorArgb,
                alignment = l?.alignment ?: t?.alignment ?: m?.alignment,
                bulletChar = when {
                    l?.bulletNone == true -> null
                    l?.bulletChar != null -> l.bulletChar
                    t?.bulletNone == true -> null
                    t?.bulletChar != null -> t.bulletChar
                    m?.bulletNone == true -> null
                    else -> m?.bulletChar
                },
                bulletNone = l?.bulletNone == true || (t?.bulletNone == true && l?.bulletChar == null),
                typefaceName = l?.typefaceName ?: t?.typefaceName ?: m?.typefaceName,
                spaceBeforePt = l?.spaceBeforePt ?: t?.spaceBeforePt ?: m?.spaceBeforePt ?: 0f,
                spaceAfterPt = l?.spaceAfterPt ?: t?.spaceAfterPt ?: m?.spaceAfterPt ?: 3f
            )
        }

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "pPr" -> {
                            inPPr = true
                            lvl = (parser.getAttributeValue(null, "lvl")?.toIntOrNull() ?: 0).coerceIn(0, 8)
                            align = when (parser.getAttributeValue(null, "algn")) {
                                "ctr" -> Layout.Alignment.ALIGN_CENTER
                                "r" -> Layout.Alignment.ALIGN_OPPOSITE
                                "l", "just" -> Layout.Alignment.ALIGN_NORMAL
                                else -> null
                            }
                            depth++
                        }
                        "buNone" -> { bulletPrefix = ""; depth++ }
                        "buChar" -> {
                            val ch = parser.getAttributeValue(null, "char") ?: "•"
                            bulletPrefix = "$ch "
                            depth++
                        }
                        "buAutoNum" -> { bulletPrefix = "• "; depth++ }
                        "spcBef" -> { if (inPPr) inSpcBef = true; depth++ }
                        "spcAft" -> { if (inPPr) inSpcAft = true; depth++ }
                        "lnSpc" -> { if (inPPr) inLnSpc = true; depth++ }
                        "spcPts" -> {
                            val pts = (parser.getAttributeValue(null, "val")?.toFloatOrNull() ?: 0f) / 100f
                            if (inSpcBef) spcBef = pts
                            if (inSpcAft) spcAft = pts
                            depth++
                        }
                        "spcPct" -> {
                            val pct = (parser.getAttributeValue(null, "val")?.toFloatOrNull() ?: 115_000f) / 100_000f
                            if (inLnSpc) lnSpcMult = pct.coerceIn(0.85f, 2.2f)
                            depth++
                        }
                        "r", "fld" -> {
                            if (tag == "r") inR = true else inFld = true
                            curSizePt = null
                            curBold = null
                            curItalic = null
                            curUnderline = false
                            curStrike = false
                            curColor = null
                            curTypeface = null
                            depth++
                        }
                        "rPr" -> {
                            if (inR || inFld) {
                                inRPr = true
                                parser.getAttributeValue(null, "sz")?.toFloatOrNull()?.let { sz ->
                                    curSizePt = (sz / 100f).coerceIn(6f, 96f)
                                }
                                parser.getAttributeValue(null, "b")?.let { curBold = it == "1" || it == "true" }
                                parser.getAttributeValue(null, "i")?.let { curItalic = it == "1" || it == "true" }
                                parser.getAttributeValue(null, "u")?.let { curUnderline = it != "none" && it.isNotBlank() }
                                parser.getAttributeValue(null, "strike")?.let { curStrike = it != "noStrike" && it.isNotBlank() }
                            }
                            depth++
                        }
                        "solidFill" -> {
                            if (inRPr) {
                                curColor = readColorInsideSolidFill(parser, theme.colors) ?: curColor
                            } else {
                                depth++
                            }
                        }
                        "latin" -> {
                            if (inRPr) {
                                curTypeface = resolveThemeFontPlaceholder(parser.getAttributeValue(null, "typeface"), theme)
                            }
                            depth++
                        }
                        "t" -> {
                            val txt = runCatching { parser.nextText() }.getOrDefault("")
                            if (txt.isNotEmpty()) {
                                val ls = levelSpec()
                                val finalPt = ((curSizePt ?: ls.fontSizePt ?: defaultPt) * fontScale).coerceIn(6f, 96f)
                                runs.add(
                                    TextRunSpec(
                                        text = txt,
                                        fontSizePt = finalPt,
                                        bold = curBold ?: ls.bold ?: defaultBold,
                                        italic = curItalic ?: ls.italic ?: false,
                                        underline = curUnderline,
                                        strike = curStrike,
                                        colorArgb = curColor ?: ls.colorArgb,
                                        typefaceName = curTypeface ?: ls.typefaceName ?: theme.minorFont
                                    )
                                )
                            }
                        }
                        "br" -> {
                            val ls = levelSpec()
                            val finalPt = ((curSizePt ?: ls.fontSizePt ?: defaultPt) * fontScale).coerceIn(6f, 96f)
                            runs.add(TextRunSpec("\n", finalPt, false, false, false, false, curColor ?: ls.colorArgb))
                            depth++
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "spcBef" -> inSpcBef = false
                        "spcAft" -> inSpcAft = false
                        "lnSpc" -> inLnSpc = false
                        "pPr" -> inPPr = false
                        "rPr" -> inRPr = false
                        "r" -> inR = false
                        "fld" -> inFld = false
                    }
                    depth--
                }
            }
        }

        if (runs.isEmpty()) return null
        val ls = levelSpec()
        val resolvedBullet = bulletPrefix ?: (ls.bulletChar?.let { "$it " } ?: "")
        return ParagraphSpec(
            runs = runs,
            alignment = align ?: ls.alignment ?: Layout.Alignment.ALIGN_NORMAL,
            bulletPrefix = resolvedBullet,
            level = lvl,
            spaceBeforePt = max(spcBef, ls.spaceBeforePt),
            spaceAfterPt = max(spcAft, ls.spaceAfterPt),
            lineSpacingMult = lnSpcMult
        )
    }

    private fun parsePicture(
        parser: XmlPullParser,
        slidePath: String,
        rels: Map<String, String>
    ): SlideElement.Picture? {
        var bounds = RectEmu(0, 0, 0, 0)
        var embedId: String? = null
        var rotDeg = 0f
        var flipH = false
        var flipV = false
        var inXfrm = false
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "blip" -> {
                            embedId = attrAnyNs(parser, "embed") ?: attrAnyNs(parser, "link")
                            depth++
                        }
                        "xfrm" -> {
                            inXfrm = true
                            parser.getAttributeValue(null, "rot")?.toFloatOrNull()?.let { rotDeg = it / 60_000f }
                            flipH = parser.getAttributeValue(null, "flipH") == "1"
                            flipV = parser.getAttributeValue(null, "flipV") == "1"
                            depth++
                        }
                        "off" -> {
                            if (inXfrm) {
                                bounds = bounds.copy(
                                    x = parser.getAttributeValue(null, "x")?.toLongOrNull() ?: bounds.x,
                                    y = parser.getAttributeValue(null, "y")?.toLongOrNull() ?: bounds.y
                                )
                            }
                            depth++
                        }
                        "ext" -> {
                            if (inXfrm) {
                                bounds = bounds.copy(
                                    w = parser.getAttributeValue(null, "cx")?.toLongOrNull() ?: bounds.w,
                                    h = parser.getAttributeValue(null, "cy")?.toLongOrNull() ?: bounds.h
                                )
                            }
                            depth++
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == "xfrm") inXfrm = false
                    depth--
                }
            }
        }

        val target = embedId?.let { rels[it] } ?: return null
        val resolved = resolveZipRelative(slidePath, target)
        if (!bounds.isValid) return null
        return SlideElement.Picture(
            bounds = bounds,
            zipEntryPath = resolved,
            rotDeg = rotDeg,
            flipH = flipH,
            flipV = flipV
        )
    }

    private fun parseGraphicFrameTable(
        parser: XmlPullParser,
        theme: ThemeSpec,
        textCollector: StringBuilder
    ): SlideElement.Table? {
        var bounds = RectEmu(0, 0, 0, 0)
        val colWidths = ArrayList<Long>()
        val rows = ArrayList<TableRowSpec>()
        var inXfrm = false
        var inTbl = false
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "xfrm" -> { inXfrm = true; depth++ }
                        "off" -> {
                            if (inXfrm) {
                                bounds = bounds.copy(
                                    x = parser.getAttributeValue(null, "x")?.toLongOrNull() ?: bounds.x,
                                    y = parser.getAttributeValue(null, "y")?.toLongOrNull() ?: bounds.y
                                )
                            }
                            depth++
                        }
                        "ext" -> {
                            if (inXfrm) {
                                bounds = bounds.copy(
                                    w = parser.getAttributeValue(null, "cx")?.toLongOrNull() ?: bounds.w,
                                    h = parser.getAttributeValue(null, "cy")?.toLongOrNull() ?: bounds.h
                                )
                            }
                            depth++
                        }
                        "tbl" -> { inTbl = true; depth++ }
                        "gridCol" -> {
                            if (inTbl) {
                                colWidths.add(parser.getAttributeValue(null, "w")?.toLongOrNull() ?: 914_400L)
                            }
                            depth++
                        }
                        "tr" -> {
                            if (inTbl) {
                                val rowH = parser.getAttributeValue(null, "h")?.toLongOrNull() ?: 457_200L
                                val cells = parseTableRow(parser, theme, textCollector)
                                rows.add(TableRowSpec(rowH, cells))
                            } else {
                                depth++
                            }
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == "xfrm") inXfrm = false
                    if (tag == "tbl") inTbl = false
                    depth--
                }
            }
        }

        if (!bounds.isValid || rows.isEmpty()) return null
        return SlideElement.Table(bounds = bounds, colWidthsEmu = colWidths, rows = rows)
    }

    private fun parseTableRow(
        parser: XmlPullParser,
        theme: ThemeSpec,
        textCollector: StringBuilder
    ): List<TableCellSpec> {
        val cells = ArrayList<TableCellSpec>()
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    if (tag == "tc") {
                        cells.add(parseTableCell(parser, theme, textCollector))
                    } else {
                        depth++
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }
        return cells
    }

    private fun parseTableCell(
        parser: XmlPullParser,
        theme: ThemeSpec,
        textCollector: StringBuilder
    ): TableCellSpec {
        val colSpan = parser.getAttributeValue(null, "gridSpan")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val rowSpan = parser.getAttributeValue(null, "rowSpan")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val vMerged = parser.getAttributeValue(null, "vMerge") == "1"
        val hMerged = parser.getAttributeValue(null, "hMerge") == "1"
        var fillArgb: Int? = null
        var borderArgb: Int? = null
        val paragraphs = ArrayList<ParagraphSpec>()
        var inTcPr = false
        var inBorder = false
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "tcPr" -> { inTcPr = true; depth++ }
                        "lnL", "lnR", "lnT", "lnB" -> { if (inTcPr) inBorder = true; depth++ }
                        "solidFill" -> {
                            if (inTcPr) {
                                val c = readColorInsideSolidFill(parser, theme.colors)
                                if (inBorder) borderArgb = borderArgb ?: c else if (fillArgb == null) fillArgb = c
                            } else {
                                depth++
                            }
                        }
                        "p" -> {
                            val p = parseParagraph(
                                parser = parser,
                                theme = theme,
                                defaultPt = 13f,
                                defaultBold = false,
                                phType = null,
                                localListStyles = emptyMap(),
                                templateStyles = emptyMap(),
                                masterStyles = MasterTextStyles(),
                                fontScale = 1.0f
                            )
                            if (p != null) {
                                paragraphs.add(p)
                                val lineStr = p.runs.joinToString("") { it.text }.trim()
                                if (lineStr.isNotEmpty()) {
                                    if (textCollector.isNotEmpty()) textCollector.append(" ")
                                    textCollector.append(lineStr)
                                }
                            }
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag in setOf("lnL", "lnR", "lnT", "lnB")) inBorder = false
                    if (tag == "tcPr") inTcPr = false
                    depth--
                }
            }
        }

        return TableCellSpec(colSpan, rowSpan, vMerged, hMerged, fillArgb, borderArgb, paragraphs)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // LEGACY .PPT (OLE2 BINARY + ESCHER SHAPES) PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private fun parseLegacyPpt() {
        isLegacyBinary = true
        Ole2ContainerReader.open(file).use { ole ->
            if (ole.hasEntry("EncryptedPackage") || ole.hasEntry("EncryptionInfo")) {
                errorMessage = "This PowerPoint file is encrypted or password-protected."
                return
            }
            val pptBytes = ole.readStream("PowerPoint Document")
            if (pptBytes == null || pptBytes.isEmpty()) {
                errorMessage = "Unsupported or corrupted .ppt presentation."
                return
            }

            // Try high-fidelity Escher + SlideAtom layout extraction first
            val positionedSlides = extractLegacyEscherSlides(pptBytes)
            val parsedFallback = extractLegacyPptSlides(pptBytes)
            val hasPositionedText = positionedSlides.any { it.plainText.isNotBlank() }
            if (positionedSlides.isNotEmpty() && (hasPositionedText || parsedFallback.isEmpty())) {
                slides = positionedSlides
                return
            }

            if (parsedFallback.isEmpty()) {
                if (positionedSlides.isNotEmpty()) {
                    slides = positionedSlides
                    return
                }
                errorMessage = "No readable slide content found in this .ppt file."
                return
            }
            legacySlides = parsedFallback
        }
    }

    private fun extractLegacyEscherSlides(bytes: ByteArray): List<SlideModel> {
        var slideWMaster = 5760L
        var slideHMaster = 4320L
        val persistOffsets = HashMap<Int, Int>()
        val slidePersistIds = ArrayList<Int>()
        val slideOutlineTexts = HashMap<Int, MutableList<Pair<Int, String>>>()

        var activeSlidePersistId = -1
        var activeTextType = -1

        fun cleanRawText(raw: String): String =
            raw.replace('\r', '\n')
                .replace('\u000B', '\n')
                .replace(Regex("[\u0000-\u0008\u000C\u000E-\u001F]"), "")
                .trim()

        fun walkDocument(start: Int, end: Int, inSlideList: Boolean) {
            var pos = start
            while (pos + 8 <= end) {
                val bb = ByteBuffer.wrap(bytes, pos, 8).slice().order(ByteOrder.LITTLE_ENDIAN)
                val verInst = bb.getShort(0).toInt() and 0xFFFF
                val ver = verInst and 0x000F
                val inst = (verInst ushr 4) and 0x0FFF
                val recType = bb.getShort(2).toInt() and 0xFFFF
                val recLen = bb.getInt(4).toLong() and 0xFFFFFFFFL
                val bodyStart = pos + 8
                val bodyEnd = min(end.toLong(), bodyStart.toLong() + recLen).toInt()
                if (bodyEnd < bodyStart) break

                val isContainer = ver == 0xF
                when {
                    recType == 0x03E9 && recLen >= 8 -> { // DocumentAtom: slideSize.x, slideSize.y in master units (576 dpi)
                        val db = ByteBuffer.wrap(bytes, bodyStart, 8).slice().order(ByteOrder.LITTLE_ENDIAN)
                        val sw = db.getInt(0).toLong()
                        val sh = db.getInt(4).toLong()
                        if (sw in 1000L..25_000L && sh in 1000L..25_000L) {
                            slideWMaster = sw
                            slideHMaster = sh
                        }
                    }
                    (recType == 0x1771 || recType == 0x1772) && recLen >= 8 -> { // PersistPtrFullBlock / PersistPtrIncrementalBlock
                        var p = bodyStart
                        while (p + 4 <= bodyEnd) {
                            val header = ByteBuffer.wrap(bytes, p, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                            val baseId = header and 0xFFFFF
                            val count = (header ushr 20) and 0xFFF
                            p += 4
                            for (i in 0 until count) {
                                if (p + 4 > bodyEnd) break
                                val offset = ByteBuffer.wrap(bytes, p, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                                persistOffsets[baseId + i] = offset
                                p += 4
                            }
                        }
                    }
                    inSlideList && recType == 0x03F3 && recLen >= 4 -> { // SlidePersistAtom
                        val persistId = ByteBuffer.wrap(bytes, bodyStart, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                        if (persistId > 0) {
                            if (!slidePersistIds.contains(persistId)) {
                                slidePersistIds.add(persistId)
                            }
                            activeSlidePersistId = persistId
                            activeTextType = -1
                        }
                    }
                    inSlideList && activeSlidePersistId > 0 && recType == 0x0F9F && recLen >= 4 -> { // TextHeaderAtom
                        activeTextType = ByteBuffer.wrap(bytes, bodyStart, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                    }
                    inSlideList && activeSlidePersistId > 0 && recType == 0x0FA0 && recLen > 0 -> { // TextCharsAtom
                        val txt = cleanRawText(String(bytes, bodyStart, bodyEnd - bodyStart, Charsets.UTF_16LE))
                        if (txt.isNotBlank()) {
                            slideOutlineTexts.getOrPut(activeSlidePersistId) { ArrayList() }.add(activeTextType to txt)
                        }
                    }
                    inSlideList && activeSlidePersistId > 0 && recType == 0x0FA8 && recLen > 0 -> { // TextBytesAtom
                        val cs = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
                        val txt = cleanRawText(String(bytes, bodyStart, bodyEnd - bodyStart, cs))
                        if (txt.isNotBlank()) {
                            slideOutlineTexts.getOrPut(activeSlidePersistId) { ArrayList() }.add(activeTextType to txt)
                        }
                    }
                }
                if (isContainer) {
                    val entering = recType == 0x0FF0 && inst == 0
                    walkDocument(bodyStart, bodyEnd, inSlideList || entering)
                }
                pos = bodyEnd
            }
        }

        walkDocument(0, bytes.size, inSlideList = false)
        if (slidePersistIds.isEmpty()) return emptyList()

        // Master unit = 1/576 inch = 1587.5 EMU (914400 / 576 = 1587.5)
        val masterToEmu = 1587.5
        val slideWEmu = (slideWMaster * masterToEmu).roundToInt().toLong().coerceAtLeast(1_000_000L)
        val slideHEmu = (slideHMaster * masterToEmu).roundToInt().toLong().coerceAtLeast(1_000_000L)

        val models = ArrayList<SlideModel>()
        for (pid in slidePersistIds) {
            val offset = persistOffsets[pid] ?: continue
            if (offset < 0 || offset + 8 > bytes.size) continue
            val bb = ByteBuffer.wrap(bytes, offset, 8).slice().order(ByteOrder.LITTLE_ENDIAN)
            val recType = bb.getShort(2).toInt() and 0xFFFF
            val recLen = bb.getInt(4).toLong() and 0xFFFFFFFFL
            if (recType != 0x03EE) continue // Slide container
            val bodyStart = offset + 8
            val bodyEnd = min(bytes.size.toLong(), bodyStart.toLong() + recLen).toInt()

            val elements = ArrayList<SlideElement>()
            val collector = StringBuilder()
            val outlineForSlide = slideOutlineTexts[pid].orEmpty()
            val usedOutlineIndices = HashSet<Int>()
            parseLegacySlideContainer(
                bytes = bytes,
                start = bodyStart,
                end = bodyEnd,
                masterToEmu = masterToEmu,
                outlineTexts = outlineForSlide,
                usedOutlineIndices = usedOutlineIndices,
                outElements = elements,
                collector = collector
            )
            // Append any SlideListWithText entries that weren't referenced by OutlineTextRefAtom
            if (outlineForSlide.isNotEmpty() && collector.isBlank()) {
                var curY = (slideHEmu * 0.08).roundToInt().toLong()
                outlineForSlide.forEachIndexed { idx, (tType, txt) ->
                    val isTitle = tType == 0 || tType == 6 || (idx == 0 && tType < 0)
                    val ptSize = if (isTitle) 30f else 20f
                    val paras = txt.lines().mapNotNull { ln ->
                        val cl = ln.trim()
                        if (cl.isEmpty()) null
                        else ParagraphSpec(
                            runs = listOf(TextRunSpec(cl, ptSize, isTitle, false, false, false, null)),
                            alignment = if (isTitle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
                        )
                    }
                    if (paras.isNotEmpty()) {
                        if (collector.isNotEmpty()) collector.append('\n')
                        collector.append(txt)
                        val boxH = if (isTitle) (slideHEmu * 0.16).roundToInt().toLong() else (slideHEmu * 0.62).roundToInt().toLong()
                        elements.add(
                            SlideElement.Shape(
                                bounds = RectEmu(
                                    x = (slideWEmu * 0.07).roundToInt().toLong(),
                                    y = curY,
                                    w = (slideWEmu * 0.86).roundToInt().toLong(),
                                    h = boxH
                                ),
                                fill = null,
                                strokeArgb = null,
                                strokeWidthPt = 0f,
                                geomType = "rect",
                                rotDeg = 0f,
                                flipH = false,
                                flipV = false,
                                bodyProps = BodyProps(),
                                paragraphs = paras
                            )
                        )
                        curY += boxH + (slideHEmu * 0.04).roundToInt().toLong()
                    }
                }
            }
            if (elements.isNotEmpty()) {
                models.add(
                    SlideModel(
                        widthEmu = slideWEmu,
                        heightEmu = slideHEmu,
                        backgroundFill = FillSpec(solidColor = Color.WHITE),
                        elements = elements,
                        plainText = collector.toString().trim(),
                        notesText = ""
                    )
                )
            }
        }
        return models
    }

    private fun parseLegacySlideContainer(
        bytes: ByteArray,
        start: Int,
        end: Int,
        masterToEmu: Double,
        outlineTexts: List<Pair<Int, String>>,
        usedOutlineIndices: MutableSet<Int>,
        outElements: MutableList<SlideElement>,
        collector: StringBuilder
    ) {
        fun cleanText(raw: String): String =
            raw.replace('\r', '\n')
                .replace('\u000B', '\n')
                .replace(Regex("[\u0000-\u0008\u000C\u000E-\u001F]"), "")

        fun appendParagraphText(rawText: String, textType: Int, paragraphs: MutableList<ParagraphSpec>) {
            val isTitle = textType == 0 || textType == 6
            val ptSize = when {
                isTitle -> 32f
                textType == 5 || textType == 7 -> 18f
                else -> 20f
            }
            val align = if (isTitle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
            rawText.lines().forEach { ln ->
                val cleanLine = ln.trim()
                if (cleanLine.isNotEmpty()) {
                    if (collector.isNotEmpty()) collector.append("\n")
                    collector.append(cleanLine)
                    paragraphs.add(
                        ParagraphSpec(
                            runs = listOf(TextRunSpec(cleanLine, ptSize, isTitle, false, false, false, null)),
                            alignment = align
                        )
                    )
                }
            }
        }

        fun parseSpContainer(s: Int, e: Int) {
            var shapeInst = 1
            var fillArgb: Int? = null
            var strokeArgb: Int? = null
            var hasFill = true
            var hasStroke = true
            var anchor: RectEmu? = null
            val paragraphs = ArrayList<ParagraphSpec>()
            var lastTextType = -1

            var p = s
            while (p + 8 <= e) {
                val bb = ByteBuffer.wrap(bytes, p, 8).slice().order(ByteOrder.LITTLE_ENDIAN)
                val verInst = bb.getShort(0).toInt() and 0xFFFF
                val ver = verInst and 0x000F
                val inst = (verInst ushr 4) and 0x0FFF
                val recType = bb.getShort(2).toInt() and 0xFFFF
                val recLen = bb.getInt(4).toLong() and 0xFFFFFFFFL
                val bs = p + 8
                val be = min(e.toLong(), bs.toLong() + recLen).toInt()
                if (be < bs) break

                when (recType) {
                    0xF00A -> { // SpAtom
                        shapeInst = inst
                    }
                    0xF00B -> { // Opt properties
                        val propCount = inst
                        var opPos = bs
                        for (i in 0 until propCount) {
                            if (opPos + 6 > be) break
                            val pb = ByteBuffer.wrap(bytes, opPos, 6).slice().order(ByteOrder.LITTLE_ENDIAN)
                            val pid = pb.getShort(0).toInt() and 0x3FFF
                            val opVal = pb.getInt(2)
                            when (pid) {
                                0x0181 -> { // fillColor (0x00BBGGRR)
                                    val r = opVal and 0xFF
                                    val g = (opVal ushr 8) and 0xFF
                                    val b = (opVal ushr 16) and 0xFF
                                    if ((opVal ushr 24) != 0x08) fillArgb = Color.rgb(r, g, b)
                                }
                                0x01BF -> { // fill boolean props
                                    if ((opVal and 0x0010_0000) != 0 && (opVal and 0x10) == 0) hasFill = false
                                }
                                0x01C0 -> { // lineColor
                                    val r = opVal and 0xFF
                                    val g = (opVal ushr 8) and 0xFF
                                    val b = (opVal ushr 16) and 0xFF
                                    if ((opVal ushr 24) != 0x08) strokeArgb = Color.rgb(r, g, b)
                                }
                                0x01FF -> { // line boolean props
                                    if ((opVal and 0x0008_0000) != 0 && (opVal and 0x08) == 0) hasStroke = false
                                }
                            }
                            opPos += 6
                        }
                    }
                    0xF00F -> { // ChildAnchor (16 bytes: left, top, right, bottom ints)
                        if (be - bs >= 16 && anchor == null) {
                            val ab = ByteBuffer.wrap(bytes, bs, 16).slice().order(ByteOrder.LITTLE_ENDIAN)
                            val left = ab.getInt(0)
                            val top = ab.getInt(4)
                            val right = ab.getInt(8)
                            val bottom = ab.getInt(12)
                            val w = right - left
                            val h = bottom - top
                            if (w > 20 && h > 20) {
                                anchor = RectEmu(
                                    x = (left * masterToEmu).roundToInt().toLong(),
                                    y = (top * masterToEmu).roundToInt().toLong(),
                                    w = (w * masterToEmu).roundToInt().toLong(),
                                    h = (h * masterToEmu).roundToInt().toLong()
                                )
                            }
                        }
                    }
                    0xF010 -> { // ClientAnchor (8-byte shorts: top,left,right,bottom OR 16-byte ints: left,top,right,bottom)
                        val recBytes = be - bs
                        if (recBytes >= 16) {
                            val ab = ByteBuffer.wrap(bytes, bs, 16).slice().order(ByteOrder.LITTLE_ENDIAN)
                            val left = ab.getInt(0)
                            val top = ab.getInt(4)
                            val right = ab.getInt(8)
                            val bottom = ab.getInt(12)
                            val w = right - left
                            val h = bottom - top
                            if (w > 20 && h > 20) {
                                anchor = RectEmu(
                                    x = (left * masterToEmu).roundToInt().toLong(),
                                    y = (top * masterToEmu).roundToInt().toLong(),
                                    w = (w * masterToEmu).roundToInt().toLong(),
                                    h = (h * masterToEmu).roundToInt().toLong()
                                )
                            }
                        } else if (recBytes >= 8) {
                            val ab = ByteBuffer.wrap(bytes, bs, 8).slice().order(ByteOrder.LITTLE_ENDIAN)
                            val top = ab.getShort(0).toInt()
                            val left = ab.getShort(2).toInt()
                            val right = ab.getShort(4).toInt()
                            val bottom = ab.getShort(6).toInt()
                            val w = (right - left)
                            val h = (bottom - top)
                            if (w > 20 && h > 20) {
                                anchor = RectEmu(
                                    x = (left * masterToEmu).roundToInt().toLong(),
                                    y = (top * masterToEmu).roundToInt().toLong(),
                                    w = (w * masterToEmu).roundToInt().toLong(),
                                    h = (h * masterToEmu).roundToInt().toLong()
                                )
                            }
                        }
                    }
                    0xF011 -> { // ClientTextbox container
                        var tp = bs
                        var rawText = ""
                        while (tp + 8 <= be) {
                            val tb = ByteBuffer.wrap(bytes, tp, 8).slice().order(ByteOrder.LITTLE_ENDIAN)
                            val tVerInst = tb.getShort(0).toInt() and 0xFFFF
                            val tVer = tVerInst and 0x000F
                            val tType = tb.getShort(2).toInt() and 0xFFFF
                            val tLen = tb.getInt(4).toLong() and 0xFFFFFFFFL
                            val tbs = tp + 8
                            val tbe = min(be.toLong(), tbs.toLong() + tLen).toInt()
                            if (tbe < tbs) break
                            when (tType) {
                                0x0F9F -> if (tbe - tbs >= 4) {
                                    lastTextType = ByteBuffer.wrap(bytes, tbs, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                                }
                                0x0FD9 -> if (tbe - tbs >= 4) { // OutlineTextRefAtom
                                    val outlineIdx = ByteBuffer.wrap(bytes, tbs, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                                    val entry = outlineTexts.getOrNull(outlineIdx)
                                    if (entry != null) {
                                        usedOutlineIndices.add(outlineIdx)
                                        if (lastTextType < 0) lastTextType = entry.first
                                        rawText = entry.second
                                    }
                                }
                                0x0FA0 -> if (tbe > tbs) {
                                    val t = cleanText(String(bytes, tbs, tbe - tbs, Charsets.UTF_16LE))
                                    if (t.isNotBlank()) rawText = if (rawText.isBlank()) t else "$rawText\n$t"
                                }
                                0x0FA8 -> if (tbe > tbs) {
                                    val cs = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
                                    val t = cleanText(String(bytes, tbs, tbe - tbs, cs))
                                    if (t.isNotBlank()) rawText = if (rawText.isBlank()) t else "$rawText\n$t"
                                }
                            }
                            if (tVer == 0xF) tp += 8 else tp = tbe
                        }
                        if (rawText.isNotBlank()) {
                            appendParagraphText(rawText, lastTextType, paragraphs)
                        }
                    }
                }
                p = if (ver == 0xF && recType != 0xF011) bs else be
            }

            val box = anchor ?: if (paragraphs.isNotEmpty()) {
                RectEmu(720_000L, 1_000_000L, 7_700_000L, 3_600_000L)
            } else {
                return
            }
            val effectiveFill = if (hasFill && fillArgb != null) FillSpec(solidColor = fillArgb) else null
            val effectiveStroke = if (hasStroke && strokeArgb != null) strokeArgb else null
            if (effectiveFill == null && effectiveStroke == null && paragraphs.isEmpty()) return
            val geom = when (shapeInst) {
                2 -> "roundRect"
                3 -> "ellipse"
                else -> "rect"
            }
            outElements.add(
                SlideElement.Shape(
                    bounds = box,
                    fill = effectiveFill,
                    strokeArgb = effectiveStroke,
                    strokeWidthPt = 1f,
                    geomType = geom,
                    rotDeg = 0f,
                    flipH = false,
                    flipV = false,
                    bodyProps = BodyProps(),
                    paragraphs = paragraphs
                )
            )
        }

        fun walk(s: Int, e: Int) {
            var p = s
            while (p + 8 <= e) {
                val bb = ByteBuffer.wrap(bytes, p, 8).slice().order(ByteOrder.LITTLE_ENDIAN)
                val ver = bb.getShort(0).toInt() and 0x000F
                val recType = bb.getShort(2).toInt() and 0xFFFF
                val recLen = bb.getInt(4).toLong() and 0xFFFFFFFFL
                val bs = p + 8
                val be = min(e.toLong(), bs.toLong() + recLen).toInt()
                if (be < bs) break
                if (recType == 0xF004) {
                    parseSpContainer(bs, be)
                } else if (ver == 0xF) {
                    walk(bs, be)
                }
                p = be
            }
        }
        walk(start, end)
    }

    private fun extractLegacyPptSlides(bytes: ByteArray): List<LegacyPptSlide> {
        val slidesFromList = ArrayList<LegacyPptSlide>()
        val fallbackTexts = ArrayList<String>()

        fun cleanText(raw: String): String {
            return raw.replace('\r', '\n')
                .replace('\u000B', '\n')
                .replace(Regex("[\u0000-\u0008\u000C\u000E-\u001F]"), "")
                .trim()
        }

        var currentSlideTitle = ""
        val currentSlideBlocks = ArrayList<String>()
        var currentTextType = -1
        var sawFirstPersist = false

        fun flushLegacySlide() {
            if (sawFirstPersist && (currentSlideTitle.isNotBlank() || currentSlideBlocks.isNotEmpty())) {
                slidesFromList.add(LegacyPptSlide(currentSlideTitle, currentSlideBlocks.toList()))
            }
            currentSlideTitle = ""
            currentSlideBlocks.clear()
            currentTextType = -1
        }

        fun walkRecords(start: Int, end: Int, inSlideList: Boolean) {
            var pos = start
            while (pos + 8 <= end) {
                val bb = ByteBuffer.wrap(bytes, pos, 8).slice().order(ByteOrder.LITTLE_ENDIAN)
                val verInst = bb.getShort(0).toInt() and 0xFFFF
                val ver = verInst and 0x000F
                val inst = (verInst ushr 4) and 0x0FFF
                val recType = bb.getShort(2).toInt() and 0xFFFF
                val recLen = bb.getInt(4).toLong() and 0xFFFFFFFFL
                val bodyStart = pos + 8
                val bodyEnd = min(end.toLong(), bodyStart.toLong() + recLen).toInt()
                if (bodyEnd < bodyStart) break

                val isContainer = ver == 0xF
                val enteringSlideList = isContainer && recType == 0x0FF0 && inst == 0

                when {
                    inSlideList && recType == 0x03F3 -> {
                        flushLegacySlide()
                        sawFirstPersist = true
                    }
                    inSlideList && recType == 0x0F9F && recLen >= 4 -> {
                        currentTextType = ByteBuffer.wrap(bytes, bodyStart, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                    }
                    recType == 0x0FA0 && recLen > 0 -> {
                        val text = cleanText(String(bytes, bodyStart, bodyEnd - bodyStart, Charsets.UTF_16LE))
                        if (text.isNotBlank()) {
                            if (inSlideList && sawFirstPersist) {
                                if ((currentTextType == 0 || currentTextType == 6) && currentSlideTitle.isBlank()) {
                                    currentSlideTitle = text
                                } else {
                                    currentSlideBlocks.add(text)
                                }
                            } else {
                                fallbackTexts.add(text)
                            }
                        }
                    }
                    recType == 0x0FA8 && recLen > 0 -> {
                        val cs = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
                        val text = cleanText(String(bytes, bodyStart, bodyEnd - bodyStart, cs))
                        if (text.isNotBlank()) {
                            if (inSlideList && sawFirstPersist) {
                                if ((currentTextType == 0 || currentTextType == 6) && currentSlideTitle.isBlank()) {
                                    currentSlideTitle = text
                                } else {
                                    currentSlideBlocks.add(text)
                                }
                            } else {
                                fallbackTexts.add(text)
                            }
                        }
                    }
                }

                if (isContainer) {
                    walkRecords(bodyStart, bodyEnd, inSlideList || enteringSlideList)
                }
                pos = bodyEnd
            }
        }

        walkRecords(0, bytes.size, inSlideList = false)
        flushLegacySlide()

        if (slidesFromList.isNotEmpty()) return slidesFromList
        if (fallbackTexts.isEmpty()) return emptyList()

        return fallbackTexts.chunked(5).mapIndexed { index, chunk ->
            LegacyPptSlide(
                title = chunk.firstOrNull()?.lines()?.firstOrNull()?.take(90) ?: "Slide ${index + 1}",
                blocks = chunk.drop(1).ifEmpty { listOf(chunk.first()) }
            )
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // CANVAS BITMAP RENDERING
    // ═══════════════════════════════════════════════════════════════════════

    override suspend fun renderPage(pageIndex: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (closed || !currentCoroutineContext().isActive) return@withContext null
        val safeWidth = width.coerceIn(160, 2600)
        val key = pageIndex to safeWidth
        val deferred = CompletableDeferred<Bitmap?>()
        val existing = inFlightRenders.putIfAbsent(key, deferred)
        if (existing != null) return@withContext existing.await()

        var bitmap: Bitmap? = null
        try {
            if (closed || !currentCoroutineContext().isActive) return@withContext null
            bitmap = if (slides.isNotEmpty()) {
                renderPptxSlideBitmap(pageIndex, safeWidth)
            } else {
                renderLegacySlideBitmap(pageIndex, safeWidth)
            }
            bitmap
        } finally {
            inFlightRenders.remove(key, deferred)
            deferred.complete(bitmap)
        }
    }

    private fun renderPptxSlideBitmap(pageIndex: Int, targetWidth: Int): Bitmap? {
        val slide = slides.getOrNull(pageIndex) ?: return null
        val ratio = (slide.widthEmu.toFloat() / slide.heightEmu.toFloat()).coerceIn(0.4f, 3.0f)
        val targetHeight = (targetWidth / ratio).roundToInt().coerceIn(120, 3200)

        val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bgRect = RectF(0f, 0f, targetWidth.toFloat(), targetHeight.toFloat())
        drawFill(canvas, bgRect, slide.backgroundFill, paint, roundedCorner = 0f, isEllipse = false)

        if (!slide.backgroundImagePath.isNullOrBlank()) {
            drawZipImageRect(canvas, slide.backgroundImagePath, bgRect, paint)
        }

        val scaleX = targetWidth.toFloat() / slide.widthEmu.toFloat()
        val scaleY = targetHeight.toFloat() / slide.heightEmu.toFloat()
        val ptToPx = EMU_PER_POINT * scaleX
        val slideBgFallback = slide.backgroundFill.solidColor
            ?: slide.backgroundFill.gradient?.colors?.firstOrNull()
            ?: Color.WHITE

        for (el in slide.elements) {
            when (el) {
                is SlideElement.Shape -> drawShape(canvas, el, slideBgFallback, scaleX, scaleY, ptToPx, paint)
                is SlideElement.Picture -> drawPicture(canvas, el, scaleX, scaleY, paint)
                is SlideElement.Table -> drawTable(canvas, el, slideBgFallback, scaleX, scaleY, ptToPx, paint)
            }
        }
        return bmp
    }

    private fun drawFill(
        canvas: Canvas,
        rect: RectF,
        fill: FillSpec,
        paint: Paint,
        roundedCorner: Float,
        isEllipse: Boolean,
        customPath: Path? = null
    ) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        when {
            fill.gradient != null -> {
                val g = fill.gradient
                val rad = Math.toRadians(g.angleDeg.toDouble())
                val cx = rect.centerX()
                val cy = rect.centerY()
                val halfDiag = max(rect.width(), rect.height()) * 0.5f
                val dx = (cos(rad) * halfDiag).toFloat()
                val dy = (sin(rad) * halfDiag).toFloat()
                paint.shader = LinearGradient(
                    cx - dx, cy - dy, cx + dx, cy + dy,
                    g.colors, g.positions, Shader.TileMode.CLAMP
                )
            }
            fill.solidColor != null -> {
                paint.color = fill.solidColor
            }
            else -> return
        }
        when {
            customPath != null -> canvas.drawPath(customPath, paint)
            isEllipse -> canvas.drawOval(rect, paint)
            roundedCorner > 0f -> canvas.drawRoundRect(rect, roundedCorner, roundedCorner, paint)
            else -> canvas.drawRect(rect, paint)
        }
        paint.shader = null
    }

    private fun buildGeometryPath(geomType: String, rect: RectF): Path? {
        return when (geomType) {
            "triangle" -> Path().apply {
                moveTo(rect.centerX(), rect.top)
                lineTo(rect.right, rect.bottom)
                lineTo(rect.left, rect.bottom)
                close()
            }
            "rtTriangle" -> Path().apply {
                moveTo(rect.left, rect.top)
                lineTo(rect.right, rect.bottom)
                lineTo(rect.left, rect.bottom)
                close()
            }
            "diamond" -> Path().apply {
                moveTo(rect.centerX(), rect.top)
                lineTo(rect.right, rect.centerY())
                lineTo(rect.centerX(), rect.bottom)
                lineTo(rect.left, rect.centerY())
                close()
            }
            "rightArrow" -> Path().apply {
                val headX = rect.left + rect.width() * 0.65f
                val bodyTop = rect.top + rect.height() * 0.25f
                val bodyBot = rect.bottom - rect.height() * 0.25f
                moveTo(rect.left, bodyTop)
                lineTo(headX, bodyTop)
                lineTo(headX, rect.top)
                lineTo(rect.right, rect.centerY())
                lineTo(headX, rect.bottom)
                lineTo(headX, bodyBot)
                lineTo(rect.left, bodyBot)
                close()
            }
            "leftArrow" -> Path().apply {
                val headX = rect.left + rect.width() * 0.35f
                val bodyTop = rect.top + rect.height() * 0.25f
                val bodyBot = rect.bottom - rect.height() * 0.25f
                moveTo(rect.right, bodyTop)
                lineTo(headX, bodyTop)
                lineTo(headX, rect.top)
                lineTo(rect.left, rect.centerY())
                lineTo(headX, rect.bottom)
                lineTo(headX, bodyBot)
                lineTo(rect.right, bodyBot)
                close()
            }
            else -> null
        }
    }

    private fun drawShape(
        canvas: Canvas,
        shape: SlideElement.Shape,
        slideBg: Int,
        scaleX: Float,
        scaleY: Float,
        ptToPx: Float,
        paint: Paint
    ) {
        val rect = RectF(
            shape.bounds.x * scaleX,
            shape.bounds.y * scaleY,
            (shape.bounds.x + shape.bounds.w) * scaleX,
            (shape.bounds.y + shape.bounds.h) * scaleY
        )
        val isLineGeom = shape.geomType == "line" || shape.geomType == "straightConnector1"
        if (!isLineGeom && (rect.width() < 2f || rect.height() < 2f)) return

        canvas.save()
        if (shape.rotDeg != 0f || shape.flipH || shape.flipV) {
            if (shape.rotDeg != 0f) canvas.rotate(shape.rotDeg, rect.centerX(), rect.centerY())
            if (shape.flipH || shape.flipV) {
                canvas.scale(if (shape.flipH) -1f else 1f, if (shape.flipV) -1f else 1f, rect.centerX(), rect.centerY())
            }
        }

        if (isLineGeom) {
            if (shape.strokeArgb != null) {
                paint.style = Paint.Style.STROKE
                paint.color = shape.strokeArgb
                paint.strokeWidth = max(1f, shape.strokeWidthPt * ptToPx)
                val yMid = if (rect.height() < 2f) rect.centerY() else rect.top
                val yEnd = if (rect.height() < 2f) rect.centerY() else rect.bottom
                canvas.drawLine(rect.left, yMid, rect.right, yEnd, paint)
            }
            canvas.restore()
            return
        }

        val isEllipse = shape.geomType == "ellipse"
        val cornerR = if (shape.geomType == "roundRect") min(rect.width(), rect.height()) * 0.08f else 0f
        val customPath = buildGeometryPath(shape.geomType, rect)

        if (shape.fill != null) {
            drawFill(canvas, rect, shape.fill, paint, cornerR, isEllipse, customPath)
        }
        if (shape.strokeArgb != null) {
            paint.style = Paint.Style.STROKE
            paint.color = shape.strokeArgb
            paint.strokeWidth = max(1f, shape.strokeWidthPt * ptToPx)
            when {
                customPath != null -> canvas.drawPath(customPath, paint)
                isEllipse -> canvas.drawOval(rect, paint)
                cornerR > 0f -> canvas.drawRoundRect(rect, cornerR, cornerR, paint)
                else -> canvas.drawRect(rect, paint)
            }
        }

        if (shape.paragraphs.isNotEmpty()) {
            val effectiveBg = shape.fill?.solidColor
                ?: shape.fill?.gradient?.colors?.firstOrNull()
                ?: slideBg
            val padL = (shape.bodyProps.lInsEmu * scaleX).coerceIn(2f, rect.width() * 0.25f)
            val padR = (shape.bodyProps.rInsEmu * scaleX).coerceIn(2f, rect.width() * 0.25f)
            val padT = (shape.bodyProps.tInsEmu * scaleY).coerceIn(2f, rect.height() * 0.25f)
            val padB = (shape.bodyProps.bInsEmu * scaleY).coerceIn(2f, rect.height() * 0.25f)
            val textWidth = (rect.width() - padL - padR).toInt().coerceAtLeast(16)
            val textHeight = (rect.height() - padT - padB).coerceAtLeast(12f)
            drawParagraphsInBox(
                canvas = canvas,
                paragraphs = shape.paragraphs,
                left = rect.left + padL,
                top = rect.top + padT,
                maxWidth = textWidth,
                maxHeight = textHeight,
                verticalAnchor = shape.bodyProps.verticalAnchor,
                fallbackBg = effectiveBg,
                ptToPx = ptToPx
            )
        }
        canvas.restore()
    }

    private fun drawPicture(
        canvas: Canvas,
        pic: SlideElement.Picture,
        scaleX: Float,
        scaleY: Float,
        paint: Paint
    ) {
        val rect = RectF(
            pic.bounds.x * scaleX,
            pic.bounds.y * scaleY,
            (pic.bounds.x + pic.bounds.w) * scaleX,
            (pic.bounds.y + pic.bounds.h) * scaleY
        )
        if (rect.width() < 2f || rect.height() < 2f) return
        canvas.save()
        if (pic.rotDeg != 0f || pic.flipH || pic.flipV) {
            if (pic.rotDeg != 0f) canvas.rotate(pic.rotDeg, rect.centerX(), rect.centerY())
            if (pic.flipH || pic.flipV) {
                canvas.scale(if (pic.flipH) -1f else 1f, if (pic.flipV) -1f else 1f, rect.centerX(), rect.centerY())
            }
        }
        drawZipImageRect(canvas, pic.zipEntryPath, rect, paint)
        canvas.restore()
    }

    private fun drawZipImageRect(canvas: Canvas, entryPath: String, rect: RectF, paint: Paint) {
        val zip = zipFile ?: return
        val entry = zip.getEntry(entryPath) ?: return
        val decoded = runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            val reqW = rect.width().roundToInt().coerceIn(64, MAX_IMAGE_DIM_PX)
            val reqH = rect.height().roundToInt().coerceIn(64, MAX_IMAGE_DIM_PX)
            var sample = 1
            while (boundsOpts.outWidth / (sample * 2) >= reqW && boundsOpts.outHeight / (sample * 2) >= reqH) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull() ?: return

        try {
            canvas.drawBitmap(decoded, null, rect, paint)
        } finally {
            decoded.recycle()
        }
    }

    private fun drawTable(
        canvas: Canvas,
        table: SlideElement.Table,
        slideBg: Int,
        scaleX: Float,
        scaleY: Float,
        ptToPx: Float,
        paint: Paint
    ) {
        val totalColEmu = table.colWidthsEmu.sum().takeIf { it > 0L } ?: table.bounds.w
        val totalRowEmu = table.rows.sumOf { it.heightEmu }.takeIf { it > 0L } ?: table.bounds.h
        val colScale = table.bounds.w.toFloat() / totalColEmu.toFloat()
        val rowScale = table.bounds.h.toFloat() / totalRowEmu.toFloat()

        var curY = table.bounds.y * scaleY
        for ((rIdx, row) in table.rows.withIndex()) {
            val rowPxH = row.heightEmu * rowScale * scaleY
            var curX = table.bounds.x * scaleX
            for ((cIdx, cell) in row.cells.withIndex()) {
                val spanCount = cell.colSpan.coerceAtLeast(1)
                val cellEmuW = (cIdx until min(cIdx + spanCount, table.colWidthsEmu.size))
                    .sumOf { table.colWidthsEmu[it] }
                    .takeIf { it > 0L }
                    ?: (totalColEmu / row.cells.size.coerceAtLeast(1))
                val cellPxW = cellEmuW * colScale * scaleX
                if (!cell.vMerged && !cell.hMerged) {
                    val cellRect = RectF(curX, curY, curX + cellPxW, curY + rowPxH)
                    val bg = cell.fillArgb ?: if (rIdx == 0) Color.rgb(232, 238, 248) else if (rIdx % 2 == 1) Color.WHITE else Color.rgb(248, 249, 252)
                    paint.style = Paint.Style.FILL
                    paint.color = bg
                    canvas.drawRect(cellRect, paint)

                    paint.style = Paint.Style.STROKE
                    paint.color = cell.borderArgb ?: Color.rgb(208, 213, 221)
                    paint.strokeWidth = max(1f, 0.8f * ptToPx)
                    canvas.drawRect(cellRect, paint)

                    if (cell.paragraphs.isNotEmpty()) {
                        val pad = max(3f, 4f * ptToPx / 12f)
                        drawParagraphsInBox(
                            canvas = canvas,
                            paragraphs = cell.paragraphs,
                            left = cellRect.left + pad,
                            top = cellRect.top + pad,
                            maxWidth = (cellRect.width() - pad * 2).toInt().coerceAtLeast(12),
                            maxHeight = (cellRect.height() - pad * 2).coerceAtLeast(12f),
                            verticalAnchor = "ctr",
                            fallbackBg = bg,
                            ptToPx = ptToPx
                        )
                    }
                }
                curX += cellPxW
            }
            curY += rowPxH
        }
    }

    private fun drawParagraphsInBox(
        canvas: Canvas,
        paragraphs: List<ParagraphSpec>,
        left: Float,
        top: Float,
        maxWidth: Int,
        maxHeight: Float,
        verticalAnchor: String,
        fallbackBg: Int,
        ptToPx: Float
    ) {
        val defaultTextColor = contrastingTextColor(fallbackBg)
        val basePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = defaultTextColor
            textSize = 16f * ptToPx
            typeface = Typeface.SANS_SERIF
        }

        fun buildLayouts(fitScale: Float): Pair<List<Triple<StaticLayout, Float, Float>>, Float> {
            val built = ArrayList<Triple<StaticLayout, Float, Float>>(paragraphs.size)
            var totalH = 0f
            for (para in paragraphs) {
                val builder = SpannableStringBuilder()
                val indentPrefix = if (para.level > 0) "  ".repeat(para.level.coerceAtMost(4)) else ""
                val prefix = indentPrefix + para.bulletPrefix
                if (prefix.isNotEmpty()) {
                    val firstRun = para.runs.firstOrNull()
                    val start = builder.length
                    builder.append(prefix)
                    val pxSize = ((firstRun?.fontSizePt ?: 16f) * ptToPx * fitScale).roundToInt().coerceIn(7, 220)
                    builder.setSpan(AbsoluteSizeSpan(pxSize, false), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(ForegroundColorSpan(firstRun?.colorArgb ?: defaultTextColor), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }

                for (run in para.runs) {
                    val start = builder.length
                    builder.append(run.text)
                    val end = builder.length
                    val pxSize = (run.fontSizePt * ptToPx * fitScale).roundToInt().coerceIn(7, 220)
                    builder.setSpan(AbsoluteSizeSpan(pxSize, false), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val color = run.colorArgb ?: defaultTextColor
                    builder.setSpan(ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val family = mapMetricCompatibleFamily(run.typefaceName)
                    if (family != null) {
                        builder.setSpan(TypefaceSpan(family), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    val style = when {
                        run.bold && run.italic -> Typeface.BOLD_ITALIC
                        run.bold -> Typeface.BOLD
                        run.italic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    if (style != Typeface.NORMAL) {
                        builder.setSpan(StyleSpan(style), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    if (run.underline) builder.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (run.strike) builder.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }

                if (builder.isEmpty()) continue
                val layout = StaticLayout.Builder.obtain(builder, 0, builder.length, basePaint, maxWidth)
                    .setAlignment(para.alignment)
                    .setLineSpacing(0f, para.lineSpacingMult)
                    .setIncludePad(false)
                    .build()
                val beforePx = para.spaceBeforePt * ptToPx * fitScale * 0.7f
                val afterPx = para.spaceAfterPt * ptToPx * fitScale * 0.7f
                built.add(Triple(layout, beforePx, afterPx))
                totalH += beforePx + layout.height + afterPx
            }
            return built to totalH
        }

        // Prevent text overflow by fitting down gently when paragraphs exceed container height
        var fitScale = 1.0f
        var (layouts, totalH) = buildLayouts(fitScale)
        if (totalH > maxHeight * 1.03f && totalH > 0f) {
            val estScale = ((maxHeight / totalH) * 0.96f).coerceIn(0.55f, 0.95f)
            val rescaled = buildLayouts(estScale)
            layouts = rescaled.first
            totalH = rescaled.second
            fitScale = estScale
        }
        val _usedScale = fitScale

        val startY = when (verticalAnchor) {
            "ctr" -> top + ((maxHeight - totalH).coerceAtLeast(0f) / 2f)
            "b" -> top + (maxHeight - totalH).coerceAtLeast(0f)
            else -> top
        }

        canvas.save()
        canvas.clipRect(left, top, left + maxWidth, top + maxHeight)
        var cursorY = startY
        for ((layout, beforePx, afterPx) in layouts) {
            cursorY += beforePx
            if (cursorY >= top + maxHeight) break
            canvas.save()
            canvas.translate(left, cursorY)
            layout.draw(canvas)
            canvas.restore()
            cursorY += layout.height + afterPx
        }
        canvas.restore()
    }

    private fun renderLegacySlideBitmap(pageIndex: Int, targetWidth: Int): Bitmap? {
        val slide = legacySlides.getOrNull(pageIndex) ?: return null
        val targetHeight = (targetWidth * 9f / 16f).roundToInt().coerceIn(120, 2400)
        val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        val scale = targetWidth.toFloat() / 1280f
        canvas.scale(scale, scale)

        val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(217, 79, 43)
        }
        canvas.drawRect(0f, 0f, 1280f, 10f, accentBarPaint)

        val padX = 84f
        val contentW = (1280f - padX * 2f).toInt()
        var cursorY = 76f

        if (slide.title.isNotBlank()) {
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(24, 24, 28)
                textSize = 40f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val titleLayout = StaticLayout.Builder.obtain(slide.title, 0, slide.title.length, titlePaint, contentW)
                .setLineSpacing(0f, 1.15f)
                .setIncludePad(false)
                .build()
            canvas.save()
            canvas.translate(padX, cursorY)
            titleLayout.draw(canvas)
            canvas.restore()
            cursorY += titleLayout.height + 28f

            val dividerPaint = Paint().apply {
                color = Color.rgb(225, 228, 234)
                strokeWidth = 2f
            }
            canvas.drawLine(padX, cursorY - 12f, 1280f - padX, cursorY - 12f, dividerPaint)
        }

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(48, 52, 60)
            textSize = 25f
            typeface = Typeface.SANS_SERIF
        }
        for (block in slide.blocks) {
            if (cursorY >= 660f) break
            val lines = block.lines().filter { it.isNotBlank() }
            for (line in lines) {
                if (cursorY >= 660f) break
                val formatted = if (line.startsWith("•")) line else "•  $line"
                val layout = StaticLayout.Builder.obtain(formatted, 0, formatted.length, bodyPaint, contentW)
                    .setLineSpacing(0f, 1.22f)
                    .setIncludePad(false)
                    .build()
                canvas.save()
                canvas.translate(padX, cursorY)
                layout.draw(canvas)
                canvas.restore()
                cursorY += layout.height + 12f
            }
        }

        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(130, 136, 148)
            textSize = 18f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("Slide ${pageIndex + 1} of ${legacySlides.size}", 1280f - padX, 686f, footerPaint)
        return bmp
    }

    // ═══════════════════════════════════════════════════════════════════════
    // HELPERS
    // ═══════════════════════════════════════════════════════════════════════

    private fun resolveThemeFontPlaceholder(raw: String?, theme: ThemeSpec): String? {
        if (raw.isNullOrBlank()) return null
        return when {
            raw.startsWith("+mj-") -> theme.majorFont
            raw.startsWith("+mn-") -> theme.minorFont
            else -> raw
        }
    }

    private fun mapMetricCompatibleFamily(fontName: String?): String? {
        if (fontName.isNullOrBlank()) return null
        val lower = fontName.lowercase(Locale.ROOT)
        return when {
            "mono" in lower || "consolas" in lower || "courier" in lower || "menlo" in lower || "code" in lower ->
                "monospace"
            "serif" in lower && "sans" !in lower || "times" in lower || "cambria" in lower || "georgia" in lower || "garamond" in lower || "palatino" in lower ->
                "serif"
            else -> "sans-serif"
        }
    }

    private fun applyLumMod(color: Int, mod: Float): Int {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(color, hsl)
        hsl[2] = (hsl[2] * mod).coerceIn(0f, 1f)
        return androidx.core.graphics.ColorUtils.HSLToColor(hsl)
    }

    private fun applyLumOff(color: Int, off: Float): Int {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(color, hsl)
        hsl[2] = (hsl[2] + off).coerceIn(0f, 1f)
        return androidx.core.graphics.ColorUtils.HSLToColor(hsl)
    }

    private fun applyTint(color: Int, tint: Float): Int {
        val r = (Color.red(color) * tint + 255f * (1f - tint)).roundToInt().coerceIn(0, 255)
        val g = (Color.green(color) * tint + 255f * (1f - tint)).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(color) * tint + 255f * (1f - tint)).roundToInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    private fun applyShade(color: Int, shade: Float): Int {
        val r = (Color.red(color) * shade).roundToInt().coerceIn(0, 255)
        val g = (Color.green(color) * shade).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(color) * shade).roundToInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    private fun mapGroupBounds(child: RectEmu, src: RectEmu?, dst: RectEmu?): RectEmu {
        if (src == null || dst == null || !src.isValid || !dst.isValid) return child
        val sx = dst.w.toDouble() / src.w.toDouble()
        val sy = dst.h.toDouble() / src.h.toDouble()
        return RectEmu(
            x = dst.x + ((child.x - src.x) * sx).roundToInt(),
            y = dst.y + ((child.y - src.y) * sy).roundToInt(),
            w = (child.w * sx).roundToInt().toLong().coerceAtLeast(1L),
            h = (child.h * sy).roundToInt().toLong().coerceAtLeast(1L)
        )
    }

    private fun contrastingTextColor(bgArgb: Int): Int {
        val r = Color.red(bgArgb)
        val g = Color.green(bgArgb)
        val b = Color.blue(bgArgb)
        val lum = (0.299 * r + 0.587 * g + 0.114 * b)
        return if (lum < 128.0) Color.WHITE else Color.rgb(26, 26, 30)
    }

    private fun parseHexColor(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim().removePrefix("#")
        return runCatching {
            when (clean.length) {
                6 -> Color.parseColor("#FF$clean")
                8 -> Color.parseColor("#$clean")
                else -> null
            }
        }.getOrNull()
    }

    private fun attrAnyNs(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val attrName = parser.getAttributeName(i)
            if (attrName == localName || attrName.endsWith(":$localName")) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun relsPathFor(partPath: String): String {
        val slash = partPath.lastIndexOf('/')
        return if (slash >= 0) {
            val dir = partPath.substring(0, slash)
            val name = partPath.substring(slash + 1)
            "$dir/_rels/$name.rels"
        } else {
            "_rels/$partPath.rels"
        }
    }

    private fun resolveZipRelative(basePath: String, target: String): String {
        if (target.startsWith("/")) return target.removePrefix("/")
        val baseDir = basePath.substringBeforeLast('/', "")
        val combined = if (baseDir.isEmpty()) target else "$baseDir/$target"
        val parts = ArrayList<String>()
        for (seg in combined.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/")
    }

    override fun close() {
        closed = true
        inFlightRenders.values.forEach { it.complete(null) }
        inFlightRenders.clear()
        synchronized(lock) {
            runCatching { zipFile?.close() }
            zipFile = null
        }
    }
}
