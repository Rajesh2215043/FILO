package com.filo.filemanager.ui.office

import android.graphics.Color
import android.util.Xml
import androidx.compose.runtime.Immutable
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipFile
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Immutable
data class CellData(
    val value: String,
    val formula: String? = null,
    val isNumeric: Boolean = false,
    val isBold: Boolean = false,
    val fillArgb: Int? = null
)

@Immutable
data class MergedCellRegion(
    val startRow: Int,
    val startCol: Int,
    val endRow: Int,
    val endCol: Int
)

@Immutable
data class SheetData(
    val name: String,
    val rowCount: Int,
    val colCount: Int,
    val cells: Map<Long, CellData>,
    val mergedRegions: List<MergedCellRegion> = emptyList(),
    val columnWidthsChars: Map<Int, Float> = emptyMap(),
    val wasTruncated: Boolean = false
) {
    fun getCell(row: Int, col: Int): CellData? = cells[cellKey(row, col)]
}

@Immutable
data class WorkbookData(
    val sheets: List<SheetData>,
    val errorMessage: String? = null
)

fun cellKey(row: Int, col: Int): Long =
    (row.toLong() shl 32) or (col.toLong() and 0xFFFFFFFFL)

fun columnIndexToName(colIndex: Int): String {
    var n = colIndex
    val sb = StringBuilder()
    while (n >= 0) {
        val rem = n % 26
        sb.append(('A'.code + rem).toChar())
        n = (n / 26) - 1
    }
    return sb.reverse().toString()
}

fun cellAddressLabel(row: Int, col: Int): String =
    "${columnIndexToName(col)}${row + 1}"

object SpreadsheetParser {
    private const val MAX_ROWS_PER_SHEET = 12_000
    private const val MAX_COLS_PER_SHEET = 256

    private val BUILTIN_DATE_IDS = setOf(14, 15, 16, 17, 18, 19, 20, 21, 22, 45, 46, 47)

    fun parse(file: File): WorkbookData {
        if (!file.exists() || !file.canRead()) {
            return WorkbookData(emptyList(), "Spreadsheet file is not accessible.")
        }
        return try {
            val ext = file.extension.lowercase(Locale.getDefault())
            when {
                ext == "csv" -> parseDelimited(file, ',')
                ext == "tsv" -> parseDelimited(file, '\t')
                Ole2ContainerReader.isOle2Header(file) -> parseXls(file)
                looksLikeZip(file) -> parseZipWorkbook(file)
                else -> parseTextOrMarkupWorkbook(file)
            }
        } catch (t: Throwable) {
            android.util.Log.e("SpreadsheetParser", "Failed to parse ${file.name}", t)
            val msg = t.message.orEmpty()
            WorkbookData(
                sheets = emptyList(),
                errorMessage = if (msg.contains("encrypt", ignoreCase = true) || msg.contains("password", ignoreCase = true)) {
                    "This spreadsheet is password-protected or encrypted."
                } else {
                    t.localizedMessage ?: "Unable to parse spreadsheet."
                }
            )
        }
    }

    private fun looksLikeZip(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val buf = ByteArray(4)
            val n = input.read(buf)
            n >= 4 && buf[0] == 0x50.toByte() && buf[1] == 0x4B.toByte() &&
                ((buf[2] == 0x03.toByte() && buf[3] == 0x04.toByte()) ||
                    (buf[2] == 0x05.toByte() && buf[3] == 0x06.toByte()))
        }
    }.getOrDefault(false)

    private fun parseZipWorkbook(file: File): WorkbookData {
        ZipFile(file).use { zip ->
            if (zip.getEntry("EncryptedPackage") != null || zip.getEntry("EncryptionInfo") != null) {
                return WorkbookData(emptyList(), "This spreadsheet is password-protected or encrypted.")
            }
            if (zip.getEntry("xl/workbook.xml") != null) {
                return parseXlsxFromZip(zip)
            }
            if (zip.getEntry("content.xml") != null) {
                return parseOdsFromZip(zip)
            }
            return parseXlsxFromZip(zip)
        }
    }

    private fun parseTextOrMarkupWorkbook(file: File): WorkbookData {
        val sample = readTextSample(file, 4096)
        val lower = sample.trimStart().lowercase(Locale.US)
        return when {
            lower.contains("<html") || lower.contains("<!doctype") || lower.contains("<table") ||
                lower.contains("<thead") || lower.contains("<tbody") || lower.contains("<tr") -> {
                parseHtmlTables(file)
            }
            (lower.startsWith("<?xml") || lower.startsWith("<workbook") || lower.contains("<ss:workbook")) &&
                (lower.contains("<worksheet") || lower.contains("<ss:worksheet") || lower.contains("<row")) -> {
                parseSpreadsheetMlXml(file)
            }
            else -> {
                val tabCount = sample.count { it == '\t' }
                val commaCount = sample.count { it == ',' }
                val semiCount = sample.count { it == ';' }
                val delim = when {
                    tabCount >= commaCount && tabCount >= semiCount && tabCount > 0 -> '\t'
                    semiCount > commaCount -> ';'
                    else -> ','
                }
                parseDelimited(file, delim)
            }
        }
    }

    private fun readTextSample(file: File, maxBytes: Int): String {
        val raw = file.inputStream().use { input ->
            val buf = ByteArray(maxBytes)
            val n = input.read(buf)
            if (n <= 0) ByteArray(0) else buf.copyOf(n)
        }
        if (raw.isEmpty()) return ""
        return when {
            raw.size >= 2 && raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte() ->
                String(raw, 2, raw.size - 2, Charsets.UTF_16LE)
            raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte() ->
                String(raw, 2, raw.size - 2, Charsets.UTF_16BE)
            raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte() ->
                String(raw, 3, raw.size - 3, Charsets.UTF_8)
            else -> String(raw, Charsets.UTF_8)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // XLSX / XLSM PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private data class CellXfStyle(
        val isBold: Boolean = false,
        val isDateFmt: Boolean = false,
        val fillArgb: Int? = null
    )

    private fun parseXlsx(file: File): WorkbookData {
        ZipFile(file).use { zip ->
            return parseXlsxFromZip(zip)
        }
    }

    private fun parseXlsxFromZip(zip: ZipFile): WorkbookData {
        val (sheetRefs, isDate1904) = parseXlsxWorkbook(zip)
        if (sheetRefs.isEmpty()) {
            return WorkbookData(emptyList(), "No worksheets found in this workbook.")
        }

        val rels = parseRelationships(zip, "xl/_rels/workbook.xml.rels")
        val sharedStrings = parseXlsxSharedStrings(zip)
        val styles = parseXlsxStyles(zip)

        val sheets = ArrayList<SheetData>(sheetRefs.size)
        for ((name, rId) in sheetRefs) {
            val target = rels[rId] ?: continue
            val sheetPath = resolveZipRelative("xl/workbook.xml", target)
            val entry = zip.getEntry(sheetPath) ?: continue
            val sheet = zip.getInputStream(entry).use { input ->
                parseXlsxSheet(name, input, sharedStrings, styles, isDate1904)
            }
            sheets.add(sheet)
        }

        if (sheets.isEmpty()) {
            return WorkbookData(emptyList(), "Unable to read worksheets from this workbook.")
        }
        return WorkbookData(sheets)
    }

    private fun parseXlsxWorkbook(zip: ZipFile): Pair<List<Pair<String, String>>, Boolean> {
        val entry = zip.getEntry("xl/workbook.xml") ?: return emptyList<Pair<String, String>>() to false
        val sheets = ArrayList<Pair<String, String>>()
        var is1904 = false
        zip.getInputStream(entry).use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(input, "UTF-8")
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (tag) {
                        "workbookPr" -> {
                            is1904 = parser.getAttributeValue(null, "date1904") in setOf("1", "true")
                        }
                        "sheet" -> {
                            val name = parser.getAttributeValue(null, "name") ?: "Sheet"
                            val rId = attrAnyNs(parser, "id") ?: ""
                            if (rId.isNotBlank()) sheets.add(name to rId)
                        }
                    }
                }
                ev = parser.next()
            }
        }
        return sheets to is1904
    }

    private fun parseXlsxSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val list = ArrayList<String>(256)
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                var inSi = false
                val sb = StringBuilder()
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> {
                            when (tag) {
                                "si" -> {
                                    inSi = true
                                    sb.setLength(0)
                                }
                                "t" -> if (inSi) {
                                    sb.append(runCatching { parser.nextText() }.getOrDefault(""))
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (tag == "si" && inSi) {
                                list.add(sb.toString())
                                inSi = false
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        return list
    }

    private fun parseXlsxStyles(zip: ZipFile): List<CellXfStyle> {
        val entry = zip.getEntry("xl/styles.xml") ?: return emptyList()
        val customDateFmtIds = HashSet<Int>()
        val fontBoldList = ArrayList<Boolean>()
        val fillColorList = ArrayList<Int?>()
        val cellXfs = ArrayList<CellXfStyle>()

        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")

                var section = ""
                var inFont = false
                var currentFontBold = false
                var inFill = false
                var currentFillColor: Int? = null
                var patternType = ""

                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> {
                            when (tag) {
                                "numFmts", "fonts", "fills", "cellXfs" -> section = tag
                                "numFmt" -> if (section == "numFmts") {
                                    val id = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull()
                                    val code = parser.getAttributeValue(null, "formatCode")?.lowercase(Locale.US) ?: ""
                                    if (id != null && looksLikeDateFormat(code)) {
                                        customDateFmtIds.add(id)
                                    }
                                }
                                "font" -> if (section == "fonts") {
                                    inFont = true
                                    currentFontBold = false
                                }
                                "b" -> if (inFont) {
                                    val v = parser.getAttributeValue(null, "val")
                                    currentFontBold = v == null || v == "1" || v == "true"
                                }
                                "fill" -> if (section == "fills") {
                                    inFill = true
                                    currentFillColor = null
                                    patternType = ""
                                }
                                "patternFill" -> if (inFill) {
                                    patternType = parser.getAttributeValue(null, "patternType") ?: ""
                                }
                                "fgColor" -> if (inFill && patternType == "solid") {
                                    val rgb = parser.getAttributeValue(null, "rgb")
                                    currentFillColor = parseXlsxArgb(rgb)
                                }
                                "xf" -> if (section == "cellXfs") {
                                    val numFmtId = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: 0
                                    val fontId = parser.getAttributeValue(null, "fontId")?.toIntOrNull() ?: 0
                                    val fillId = parser.getAttributeValue(null, "fillId")?.toIntOrNull() ?: 0
                                    val isDate = numFmtId in BUILTIN_DATE_IDS || numFmtId in customDateFmtIds
                                    val isBold = fontBoldList.getOrElse(fontId) { false }
                                    val fill = fillColorList.getOrElse(fillId) { null }
                                    cellXfs.add(CellXfStyle(isBold = isBold, isDateFmt = isDate, fillArgb = fill))
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (tag) {
                                "font" -> if (inFont) {
                                    fontBoldList.add(currentFontBold)
                                    inFont = false
                                }
                                "fill" -> if (inFill) {
                                    fillColorList.add(currentFillColor)
                                    inFill = false
                                }
                                "numFmts", "fonts", "fills", "cellXfs" -> section = ""
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        return cellXfs
    }

    private fun parseXlsxSheet(
        sheetName: String,
        input: java.io.InputStream,
        sharedStrings: List<String>,
        styles: List<CellXfStyle>,
        isDate1904: Boolean
    ): SheetData {
        val cells = HashMap<Long, CellData>(512)
        val merges = ArrayList<MergedCellRegion>()
        val colWidths = HashMap<Int, Float>()
        var maxRow = 0
        var maxCol = 0
        var truncated = false

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")

        var currentRowIdx = 0
        var nextAutoColIdx = 0
        var inCell = false
        var cellRow = 0
        var cellCol = 0
        var cellType = "n"
        var cellStyleIdx = 0
        var cellFormula: String? = null
        var cellValueRaw: String? = null
        var inInlineStr = false
        val inlineStrBuf = StringBuilder()

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "col" -> {
                            val minC = (parser.getAttributeValue(null, "min")?.toIntOrNull() ?: 1) - 1
                            val maxC = (parser.getAttributeValue(null, "max")?.toIntOrNull() ?: (minC + 1)) - 1
                            val width = parser.getAttributeValue(null, "width")?.toFloatOrNull()
                            if (width != null && width > 0f) {
                                for (c in minC..min(maxC, MAX_COLS_PER_SHEET - 1)) {
                                    if (c >= 0) colWidths[c] = width
                                }
                            }
                        }
                        "row" -> {
                            val r = parser.getAttributeValue(null, "r")?.toIntOrNull()
                            currentRowIdx = if (r != null) (r - 1).coerceAtLeast(0) else currentRowIdx
                            nextAutoColIdx = 0
                            if (currentRowIdx >= MAX_ROWS_PER_SHEET) {
                                truncated = true
                            }
                        }
                        "c" -> {
                            if (currentRowIdx < MAX_ROWS_PER_SHEET) {
                                inCell = true
                                val ref = parser.getAttributeValue(null, "r")
                                if (!ref.isNullOrBlank()) {
                                    val (r, c) = parseCellRef(ref)
                                    cellRow = r
                                    cellCol = c
                                    nextAutoColIdx = c + 1
                                } else {
                                    cellRow = currentRowIdx
                                    cellCol = nextAutoColIdx++
                                }
                                cellType = parser.getAttributeValue(null, "t") ?: "n"
                                cellStyleIdx = parser.getAttributeValue(null, "s")?.toIntOrNull() ?: 0
                                cellFormula = null
                                cellValueRaw = null
                                inInlineStr = false
                                inlineStrBuf.setLength(0)
                            }
                        }
                        "f" -> if (inCell) {
                            cellFormula = runCatching { parser.nextText() }.getOrNull()?.takeIf { it.isNotBlank() }
                        }
                        "v" -> if (inCell) {
                            cellValueRaw = runCatching { parser.nextText() }.getOrNull()
                        }
                        "is" -> if (inCell) {
                            inInlineStr = true
                        }
                        "t" -> if (inCell && inInlineStr) {
                            inlineStrBuf.append(runCatching { parser.nextText() }.getOrDefault(""))
                        }
                        "mergeCell" -> {
                            val ref = parser.getAttributeValue(null, "ref")
                            parseMergeRange(ref)?.let { merges.add(it) }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "is" -> inInlineStr = false
                        "c" -> if (inCell) {
                            inCell = false
                            if (cellRow in 0 until MAX_ROWS_PER_SHEET && cellCol in 0 until MAX_COLS_PER_SHEET) {
                                val style = styles.getOrElse(cellStyleIdx) { CellXfStyle() }
                                val formatted = formatXlsxCellValue(
                                    type = cellType,
                                    raw = cellValueRaw,
                                    inlineStr = inlineStrBuf.toString(),
                                    sharedStrings = sharedStrings,
                                    isDateFmt = style.isDateFmt,
                                    isDate1904 = isDate1904
                                )
                                val isNum = cellType == "n" && !style.isDateFmt && formatted.toDoubleOrNull() != null
                                if (formatted.isNotEmpty() || cellFormula != null || style.fillArgb != null) {
                                    cells[cellKey(cellRow, cellCol)] = CellData(
                                        value = formatted,
                                        formula = cellFormula?.let { "=$it" },
                                        isNumeric = isNum,
                                        isBold = style.isBold,
                                        fillArgb = style.fillArgb
                                    )
                                    if (cellRow + 1 > maxRow) maxRow = cellRow + 1
                                    if (cellCol + 1 > maxCol) maxCol = cellCol + 1
                                }
                            }
                        }
                        "row" -> currentRowIdx++
                    }
                }
            }
            if (truncated) break
            ev = parser.next()
        }

        return SheetData(
            name = sheetName,
            rowCount = maxRow.coerceAtLeast(1),
            colCount = maxCol.coerceAtLeast(1),
            cells = cells,
            mergedRegions = merges,
            columnWidthsChars = colWidths,
            wasTruncated = truncated
        )
    }

    private fun formatXlsxCellValue(
        type: String,
        raw: String?,
        inlineStr: String,
        sharedStrings: List<String>,
        isDateFmt: Boolean,
        isDate1904: Boolean
    ): String {
        return when (type) {
            "s" -> {
                val idx = raw?.toIntOrNull()
                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
            }
            "inlineStr" -> inlineStr
            "str", "e" -> raw.orEmpty()
            "b" -> if (raw == "1" || raw.equals("true", true)) "TRUE" else "FALSE"
            else -> {
                val d = raw?.toDoubleOrNull() ?: return raw.orEmpty()
                if (isDateFmt && d >= 1.0 && d < 2958466.0) {
                    formatExcelSerialDate(d, isDate1904)
                } else {
                    formatDoubleClean(d)
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // LEGACY .XLS (OLE2 BIFF5 / BIFF8) PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private data class BiffBoundSheet(val offset: Int, val name: String)

    private fun parseXls(file: File): WorkbookData {
        Ole2ContainerReader.open(file).use { ole ->
            if (ole.hasEntry("EncryptedPackage") || ole.hasEntry("EncryptionInfo")) {
                return WorkbookData(emptyList(), "This Excel file is encrypted or password-protected.")
            }
            val wbStream = ole.readStream("Workbook")
            val bookStream = ole.readStream("Book")
            val stream = wbStream ?: bookStream
            if (stream == null || stream.isEmpty()) {
                return WorkbookData(emptyList(), "Unsupported or corrupted .xls workbook.")
            }

            var isBiff8 = wbStream != null
            var is1904 = false
            val boundSheets = ArrayList<BiffBoundSheet>()
            var sharedStrings = emptyList<String>()
            var sawGlobalsBof = false
            var firstWorksheetBof = -1

            // First pass: read Workbook Globals substream up to first EOF (0x000A)
            var pos = 0
            while (pos + 4 <= stream.size) {
                val bb = ByteBuffer.wrap(stream, pos, 4).slice().order(ByteOrder.LITTLE_ENDIAN)
                val opcode = bb.getShort(0).toInt() and 0xFFFF
                val len = bb.getShort(2).toInt() and 0xFFFF
                val bodyStart = pos + 4
                val bodyEnd = min(stream.size, bodyStart + len)
                if (bodyEnd < bodyStart) break

                when (opcode) {
                    0x0809, 0x0409, 0x0209, 0x0009 -> if (len >= 4) { // BOF
                        val rbb = ByteBuffer.wrap(stream, bodyStart, bodyEnd - bodyStart).slice().order(ByteOrder.LITTLE_ENDIAN)
                        val ver = rbb.getShort(0).toInt() and 0xFFFF
                        val substreamType = rbb.getShort(2).toInt() and 0xFFFF
                        if (!sawGlobalsBof) {
                            sawGlobalsBof = true
                            isBiff8 = ver >= 0x0600
                            if (substreamType == 0x0010) {
                                firstWorksheetBof = pos
                            }
                        } else if (substreamType == 0x0010 && firstWorksheetBof < 0) {
                            firstWorksheetBof = pos
                        }
                    }
                    0x000A -> { // EOF of Globals
                        break
                    }
                    0x0022 -> if (len >= 2) { // DATEMODE
                        is1904 = (ByteBuffer.wrap(stream, bodyStart, 2).slice().order(ByteOrder.LITTLE_ENDIAN).getShort(0).toInt() == 1)
                    }
                    0x0085 -> if (len >= 7) { // BOUNDSHEET
                        val rbb = ByteBuffer.wrap(stream, bodyStart, bodyEnd - bodyStart).slice().order(ByteOrder.LITTLE_ENDIAN)
                        val bofOffset = rbb.getInt(0)
                        val hidden = rbb.get(4).toInt() and 0x03
                        val type = rbb.get(5).toInt() and 0xFF
                        val cch = rbb.get(6).toInt() and 0xFF
                        val name = if (isBiff8 && len >= 8) {
                            val flags = rbb.get(7).toInt() and 0xFF
                            readBiffShortString(stream, bodyStart + 8, bodyEnd, cch, (flags and 0x01) != 0)
                        } else {
                            readBiffShortString(stream, bodyStart + 7, bodyEnd, cch, false)
                        }
                        if (type == 0x00 && hidden != 0x02) { // Worksheet & not very hidden
                            boundSheets.add(BiffBoundSheet(bofOffset, name.ifBlank { "Sheet${boundSheets.size + 1}" }))
                        }
                    }
                    0x00FC -> { // SST + optional CONTINUE (0x003C)
                        val (parsedSst, nextPos) = parseBiffSst(stream, pos)
                        sharedStrings = parsedSst
                        pos = nextPos
                        continue
                    }
                }
                pos = bodyEnd
            }

            if (boundSheets.isEmpty()) {
                // Single-sheet BIFF4/BIFF5 files or streams without BOUNDSHEET
                val fallbackOffset = if (firstWorksheetBof >= 0) firstWorksheetBof else 0
                boundSheets.add(BiffBoundSheet(fallbackOffset, file.nameWithoutExtension.ifBlank { "Sheet1" }))
            }

            val sheets = ArrayList<SheetData>(boundSheets.size)
            for (bs in boundSheets) {
                sheets.add(parseBiffSheet(stream, bs, sharedStrings, is1904, isBiff8))
            }
            return WorkbookData(sheets)
        }
    }

    private fun parseBiffSst(stream: ByteArray, startPos: Int): Pair<List<String>, Int> {
        val chunks = ArrayList<Pair<Int, Int>>()
        var cur = startPos
        var expectedCount = 0
        var first = true

        while (cur + 4 <= stream.size) {
            val bb = ByteBuffer.wrap(stream, cur, 4).slice().order(ByteOrder.LITTLE_ENDIAN)
            val op = bb.getShort(0).toInt() and 0xFFFF
            val len = bb.getShort(2).toInt() and 0xFFFF
            if (first) {
                if (op != 0x00FC || len < 8) break
                expectedCount = ByteBuffer.wrap(stream, cur + 8, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                chunks.add((cur + 12) to min(stream.size, cur + 4 + len))
                first = false
            } else if (op == 0x003C) { // CONTINUE
                chunks.add((cur + 4) to min(stream.size, cur + 4 + len))
            } else {
                break
            }
            cur += 4 + len
        }

        if (chunks.isEmpty() || expectedCount <= 0) return emptyList<String>() to cur

        var chunkIdx = 0
        var chunkPos = chunks[0].first

        fun hasBytes(): Boolean {
            while (chunkIdx < chunks.size && chunkPos >= chunks[chunkIdx].second) {
                chunkIdx++
                if (chunkIdx < chunks.size) chunkPos = chunks[chunkIdx].first
            }
            return chunkIdx < chunks.size
        }

        fun readByte(): Int {
            if (!hasBytes()) return -1
            return stream[chunkPos++].toInt() and 0xFF
        }

        fun readUShort(): Int {
            val b0 = readByte()
            val b1 = readByte()
            if (b0 < 0 || b1 < 0) return -1
            return b0 or (b1 shl 8)
        }

        fun readInt(): Int {
            val b0 = readByte(); val b1 = readByte(); val b2 = readByte(); val b3 = readByte()
            if (b0 < 0 || b1 < 0 || b2 < 0 || b3 < 0) return 0
            return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }

        fun skipBytes(count: Int) {
            var rem = count
            while (rem > 0 && hasBytes()) {
                val avail = chunks[chunkIdx].second - chunkPos
                val take = min(rem, avail)
                chunkPos += take
                rem -= take
            }
        }

        val result = ArrayList<String>(min(expectedCount, 100_000))
        for (i in 0 until expectedCount) {
            if (!hasBytes()) break
            val cch = readUShort()
            if (cch < 0) break
            val flags = readByte()
            if (flags < 0) break
            var isUtf16 = (flags and 0x01) != 0
            val hasExt = (flags and 0x04) != 0
            val hasRich = (flags and 0x08) != 0
            val rtRuns = if (hasRich) readUShort().coerceAtLeast(0) else 0
            val extBytes = if (hasExt) readInt().coerceAtLeast(0) else 0

            val sb = StringBuilder(cch)
            var charsLeft = cch
            while (charsLeft > 0) {
                if (!hasBytes()) break
                val availBytes = chunks[chunkIdx].second - chunkPos
                if (availBytes <= 0) continue
                val maxCharsInChunk = if (isUtf16) availBytes / 2 else availBytes
                val takeChars = min(charsLeft, maxCharsInChunk)
                if (takeChars > 0) {
                    if (isUtf16) {
                        for (c in 0 until takeChars) {
                            val lo = stream[chunkPos++].toInt() and 0xFF
                            val hi = stream[chunkPos++].toInt() and 0xFF
                            sb.append((lo or (hi shl 8)).toChar())
                        }
                    } else {
                        for (c in 0 until takeChars) {
                            sb.append((stream[chunkPos++].toInt() and 0xFF).toChar())
                        }
                    }
                    charsLeft -= takeChars
                }
                if (charsLeft > 0 && chunkPos >= chunks[chunkIdx].second) {
                    if (!hasBytes()) break
                    val contFlag = readByte()
                    if (contFlag < 0) break
                    isUtf16 = (contFlag and 0x01) != 0
                }
            }
            if (rtRuns > 0) skipBytes(rtRuns * 4)
            if (extBytes > 0) skipBytes(extBytes)
            result.add(sb.toString())
        }

        return result to cur
    }

    private fun parseBiffSheet(
        stream: ByteArray,
        sheet: BiffBoundSheet,
        sst: List<String>,
        is1904: Boolean,
        globalsIsBiff8: Boolean
    ): SheetData {
        val cells = HashMap<Long, CellData>(256)
        val merges = ArrayList<MergedCellRegion>()
        var maxRow = 0
        var maxCol = 0
        var truncated = false
        var lastFormulaPos: Pair<Int, Int>? = null
        var sheetIsBiff8 = globalsIsBiff8

        var pos = sheet.offset.coerceAtLeast(0)
        var started = false

        while (pos + 4 <= stream.size) {
            val bb = ByteBuffer.wrap(stream, pos, 4).slice().order(ByteOrder.LITTLE_ENDIAN)
            val op = bb.getShort(0).toInt() and 0xFFFF
            val len = bb.getShort(2).toInt() and 0xFFFF
            val bodyStart = pos + 4
            val bodyEnd = min(stream.size, bodyStart + len)
            if (bodyEnd < bodyStart) break

            if (op == 0x0809 || op == 0x0409 || op == 0x0209 || op == 0x0009) {
                started = true
                if (len >= 2) {
                    val ver = ByteBuffer.wrap(stream, bodyStart, 2).slice().order(ByteOrder.LITTLE_ENDIAN).getShort(0).toInt() and 0xFFFF
                    if (ver != 0) sheetIsBiff8 = ver >= 0x0600
                }
            }
            if (started && op == 0x000A) break // EOF of worksheet

            val rbb = ByteBuffer.wrap(stream, bodyStart, bodyEnd - bodyStart).slice().order(ByteOrder.LITTLE_ENDIAN)
            when (op) {
                0x0203 -> if (bodyEnd - bodyStart >= 14) { // NUMBER
                    val r = rbb.getShort(0).toInt() and 0xFFFF
                    val c = rbb.getShort(2).toInt() and 0xFFFF
                    val d = rbb.getDouble(6)
                    if (r < MAX_ROWS_PER_SHEET && c < MAX_COLS_PER_SHEET) {
                        cells[cellKey(r, c)] = CellData(formatDoubleClean(d), isNumeric = true)
                        maxRow = max(maxRow, r + 1)
                        maxCol = max(maxCol, c + 1)
                    } else if (r >= MAX_ROWS_PER_SHEET) truncated = true
                }
                0x027E -> if (bodyEnd - bodyStart >= 10) { // RK
                    val r = rbb.getShort(0).toInt() and 0xFFFF
                    val c = rbb.getShort(2).toInt() and 0xFFFF
                    val rkVal = decodeRk(rbb.getInt(6))
                    if (r < MAX_ROWS_PER_SHEET && c < MAX_COLS_PER_SHEET) {
                        cells[cellKey(r, c)] = CellData(formatDoubleClean(rkVal), isNumeric = true)
                        maxRow = max(maxRow, r + 1)
                        maxCol = max(maxCol, c + 1)
                    } else if (r >= MAX_ROWS_PER_SHEET) truncated = true
                }
                0x00BD -> if (bodyEnd - bodyStart >= 10) { // MULRK
                    val r = rbb.getShort(0).toInt() and 0xFFFF
                    val firstCol = rbb.getShort(2).toInt() and 0xFFFF
                    val count = (bodyEnd - bodyStart - 6) / 6
                    for (i in 0 until count) {
                        val c = firstCol + i
                        val rkVal = decodeRk(rbb.getInt(4 + i * 6 + 2))
                        if (r < MAX_ROWS_PER_SHEET && c < MAX_COLS_PER_SHEET) {
                            cells[cellKey(r, c)] = CellData(formatDoubleClean(rkVal), isNumeric = true)
                            maxRow = max(maxRow, r + 1)
                            maxCol = max(maxCol, c + 1)
                        }
                    }
                }
                0x00FD -> if (bodyEnd - bodyStart >= 10) { // LABELSST
                    val r = rbb.getShort(0).toInt() and 0xFFFF
                    val c = rbb.getShort(2).toInt() and 0xFFFF
                    val sstIdx = rbb.getInt(6)
                    val txt = sst.getOrElse(sstIdx) { "" }
                    if (r < MAX_ROWS_PER_SHEET && c < MAX_COLS_PER_SHEET) {
                        cells[cellKey(r, c)] = CellData(txt)
                        maxRow = max(maxRow, r + 1)
                        maxCol = max(maxCol, c + 1)
                    } else if (r >= MAX_ROWS_PER_SHEET) truncated = true
                }
                0x0204, 0x00D6 -> if (bodyEnd - bodyStart >= 8) { // LABEL / RSTRING
                    val r = rbb.getShort(0).toInt() and 0xFFFF
                    val c = rbb.getShort(2).toInt() and 0xFFFF
                    val cch = rbb.getShort(6).toInt() and 0xFFFF
                    val txt = if (sheetIsBiff8 && bodyEnd - bodyStart >= 9) {
                        val flags = rbb.get(8).toInt() and 0xFF
                        readBiffShortString(stream, bodyStart + 9, bodyEnd, cch, (flags and 0x01) != 0)
                    } else {
                        readBiffShortString(stream, bodyStart + 8, bodyEnd, cch, false)
                    }
                    if (r < MAX_ROWS_PER_SHEET && c < MAX_COLS_PER_SHEET) {
                        cells[cellKey(r, c)] = CellData(txt)
                        maxRow = max(maxRow, r + 1)
                        maxCol = max(maxCol, c + 1)
                    }
                }
                0x0205 -> if (bodyEnd - bodyStart >= 8) { // BOOLERR
                    val r = rbb.getShort(0).toInt() and 0xFFFF
                    val c = rbb.getShort(2).toInt() and 0xFFFF
                    val v = rbb.get(6).toInt() and 0xFF
                    val isErr = (rbb.get(7).toInt() and 0xFF) == 1
                    val txt = if (isErr) "#ERR" else if (v != 0) "TRUE" else "FALSE"
                    if (r < MAX_ROWS_PER_SHEET && c < MAX_COLS_PER_SHEET) {
                        cells[cellKey(r, c)] = CellData(txt)
                        maxRow = max(maxRow, r + 1)
                        maxCol = max(maxCol, c + 1)
                    }
                }
                0x0006 -> if (bodyEnd - bodyStart >= 14) { // FORMULA cached value
                    val r = rbb.getShort(0).toInt() and 0xFFFF
                    val c = rbb.getShort(2).toInt() and 0xFFFF
                    val marker = rbb.getShort(12).toInt() and 0xFFFF
                    if (r < MAX_ROWS_PER_SHEET && c < MAX_COLS_PER_SHEET) {
                        if (marker == 0xFFFF) {
                            val subType = rbb.get(6).toInt() and 0xFF
                            when (subType) {
                                0 -> lastFormulaPos = r to c // STRING record follows
                                1 -> cells[cellKey(r, c)] = CellData(if (rbb.get(8).toInt() != 0) "TRUE" else "FALSE")
                                2 -> cells[cellKey(r, c)] = CellData("#ERR")
                                3 -> cells[cellKey(r, c)] = CellData("")
                            }
                        } else {
                            val d = rbb.getDouble(6)
                            cells[cellKey(r, c)] = CellData(formatDoubleClean(d), isNumeric = true)
                            lastFormulaPos = null
                        }
                        maxRow = max(maxRow, r + 1)
                        maxCol = max(maxCol, c + 1)
                    }
                }
                0x0207 -> { // STRING cached formula result
                    val target = lastFormulaPos
                    if (target != null && bodyEnd - bodyStart >= 2) {
                        val cch = rbb.getShort(0).toInt() and 0xFFFF
                        val txt = if (sheetIsBiff8 && bodyEnd - bodyStart >= 3) {
                            val flags = rbb.get(2).toInt() and 0xFF
                            readBiffShortString(stream, bodyStart + 3, bodyEnd, cch, (flags and 0x01) != 0)
                        } else {
                            readBiffShortString(stream, bodyStart + 2, bodyEnd, cch, false)
                        }
                        cells[cellKey(target.first, target.second)] = CellData(txt)
                    }
                    lastFormulaPos = null
                }
                0x00E5 -> if (bodyEnd - bodyStart >= 2) { // MERGEDCELLS
                    val count = rbb.getShort(0).toInt() and 0xFFFF
                    var off = 2
                    for (i in 0 until count) {
                        if (off + 8 > bodyEnd - bodyStart) break
                        val r1 = rbb.getShort(off).toInt() and 0xFFFF
                        val r2 = rbb.getShort(off + 2).toInt() and 0xFFFF
                        val c1 = rbb.getShort(off + 4).toInt() and 0xFFFF
                        val c2 = rbb.getShort(off + 6).toInt() and 0xFFFF
                        merges.add(MergedCellRegion(r1, c1, r2, c2))
                        off += 8
                    }
                }
            }
            pos = bodyEnd
        }

        if (is1904 && maxRow < 0) Unit

        return SheetData(
            name = sheet.name,
            rowCount = maxRow.coerceAtLeast(1),
            colCount = maxCol.coerceAtLeast(1),
            cells = cells,
            mergedRegions = merges,
            wasTruncated = truncated
        )
    }

    private fun decodeRk(rk: Int): Double {
        val isDiv100 = (rk and 0x01) != 0
        val isInt = (rk and 0x02) != 0
        val value = if (isInt) {
            (rk shr 2).toDouble()
        } else {
            val highBits = (rk and -4).toLong() shl 32
            java.lang.Double.longBitsToDouble(highBits)
        }
        return if (isDiv100) value / 100.0 else value
    }

    private fun readBiffShortString(
        bytes: ByteArray,
        start: Int,
        end: Int,
        charCount: Int,
        isUtf16: Boolean
    ): String {
        if (start >= end || charCount <= 0) return ""
        return if (isUtf16) {
            val availChars = min(charCount, (end - start) / 2)
            String(bytes, start, availChars * 2, Charsets.UTF_16LE)
        } else {
            val availChars = min(charCount, end - start)
            String(bytes, start, availChars, Charsets.ISO_8859_1)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // DELIMITED (CSV / TSV) PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private fun parseDelimited(file: File, delimiter: Char): WorkbookData {
        val cells = HashMap<Long, CellData>(256)
        var maxRow = 0
        var maxCol = 0
        var truncated = false

        val bis = BufferedInputStream(FileInputStream(file), 16 * 1024)
        bis.mark(4)
        val b0 = bis.read()
        val b1 = bis.read()
        val b2 = bis.read()
        val charset = when {
            b0 == 0xEF && b1 == 0xBB && b2 == 0xBF -> Charsets.UTF_8
            b0 == 0xFF && b1 == 0xFE -> {
                bis.reset()
                bis.skip(2)
                Charsets.UTF_16LE
            }
            b0 == 0xFE && b1 == 0xFF -> {
                bis.reset()
                bis.skip(2)
                Charsets.UTF_16BE
            }
            else -> {
                bis.reset()
                Charsets.UTF_8
            }
        }

        BufferedReader(InputStreamReader(bis, charset), 16 * 1024).use { reader ->
            var rowIdx = 0
            var colIdx = 0
            val cur = StringBuilder()
            var inQuotes = false
            var atFieldStart = true
            var rowHasContent = false

            fun commitCell() {
                if (colIdx < MAX_COLS_PER_SHEET) {
                    val v = cur.toString()
                    if (v.isNotEmpty()) {
                        cells[cellKey(rowIdx, colIdx)] = CellData(
                            value = v,
                            isNumeric = v.toDoubleOrNull() != null,
                            isBold = rowIdx == 0
                        )
                    }
                    if (colIdx + 1 > maxCol) maxCol = colIdx + 1
                }
                cur.setLength(0)
                colIdx++
                atFieldStart = true
            }

            fun finishRow(): Boolean {
                commitCell()
                rowIdx++
                if (rowIdx > maxRow) maxRow = rowIdx
                colIdx = 0
                rowHasContent = false
                atFieldStart = true
                if (rowIdx >= MAX_ROWS_PER_SHEET) {
                    truncated = true
                    return false
                }
                return true
            }

            var chInt = reader.read()
            while (chInt != -1) {
                val ch = chInt.toChar()
                if (inQuotes) {
                    if (ch == '"') {
                        reader.mark(1)
                        val next = reader.read()
                        if (next == '"'.code) {
                            cur.append('"')
                        } else {
                            inQuotes = false
                            if (next != -1) reader.reset()
                        }
                    } else {
                        cur.append(ch)
                    }
                    rowHasContent = true
                    atFieldStart = false
                } else {
                    when {
                        ch == '"' && atFieldStart -> {
                            inQuotes = true
                            rowHasContent = true
                            atFieldStart = false
                        }
                        ch == delimiter -> {
                            rowHasContent = true
                            commitCell()
                        }
                        ch == '\r' -> {
                            reader.mark(1)
                            val next = reader.read()
                            if (next != '\n'.code && next != -1) {
                                reader.reset()
                            }
                            if (!finishRow()) break
                        }
                        ch == '\n' -> {
                            if (!finishRow()) break
                        }
                        else -> {
                            cur.append(ch)
                            rowHasContent = true
                            atFieldStart = false
                        }
                    }
                }
                chInt = reader.read()
            }

            if (!truncated && (rowHasContent || cur.isNotEmpty() || colIdx > 0)) {
                finishRow()
            }
        }

        return WorkbookData(
            listOf(
                SheetData(
                    name = file.nameWithoutExtension.ifBlank { "Sheet1" },
                    rowCount = maxRow.coerceAtLeast(1),
                    colCount = maxCol.coerceAtLeast(1),
                    cells = cells,
                    wasTruncated = truncated
                )
            )
        )
    }

    // ═══════════════════════════════════════════════════════════════════════
    // ODS (OPENDOCUMENT SPREADSHEET) PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private fun parseOdsFromZip(zip: ZipFile): WorkbookData {
        val entry = zip.getEntry("content.xml")
            ?: return WorkbookData(emptyList(), "Missing content.xml in ODS spreadsheet.")
        val sheets = ArrayList<SheetData>()

        zip.getInputStream(entry).use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(input, "UTF-8")

            var inTable = false
            var sheetName = "Sheet1"
            var cells = HashMap<Long, CellData>(256)
            var merges = ArrayList<MergedCellRegion>()
            var maxRow = 0
            var maxCol = 0
            var truncated = false

            var inRow = false
            var rowIdx = 0
            var rowRepeat = 1
            var colIdx = 0
            var inCell = false
            var colRepeat = 1
            var colSpan = 1
            var rowSpan = 1
            var cellType: String? = null
            var cellValueAttr: String? = null
            var cellFormula: String? = null
            var inTextP = false
            val textBuf = StringBuilder()
            val rowCellsBuffer = ArrayList<Triple<IntRange, CellData?, Pair<Int, Int>>>()

            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        when (tag) {
                            "table" -> {
                                inTable = true
                                sheetName = attrAnyNs(parser, "name")?.ifBlank { "Sheet${sheets.size + 1}" }
                                    ?: "Sheet${sheets.size + 1}"
                                cells = HashMap(256)
                                merges = ArrayList()
                                maxRow = 0
                                maxCol = 0
                                truncated = false
                                rowIdx = 0
                            }
                            "table-row" -> if (inTable && rowIdx < MAX_ROWS_PER_SHEET) {
                                inRow = true
                                rowRepeat = (attrAnyNs(parser, "number-rows-repeated")?.toIntOrNull() ?: 1)
                                    .coerceIn(1, MAX_ROWS_PER_SHEET)
                                colIdx = 0
                                rowCellsBuffer.clear()
                            }
                            "table-cell", "covered-table-cell" -> if (inRow && colIdx < MAX_COLS_PER_SHEET) {
                                inCell = true
                                colRepeat = (attrAnyNs(parser, "number-columns-repeated")?.toIntOrNull() ?: 1)
                                    .coerceIn(1, MAX_COLS_PER_SHEET)
                                if (tag == "table-cell") {
                                    colSpan = (attrAnyNs(parser, "number-columns-spanned")?.toIntOrNull() ?: 1).coerceAtLeast(1)
                                    rowSpan = (attrAnyNs(parser, "number-rows-spanned")?.toIntOrNull() ?: 1).coerceAtLeast(1)
                                    cellType = attrAnyNs(parser, "value-type")
                                    cellValueAttr = attrAnyNs(parser, "value")
                                        ?: attrAnyNs(parser, "date-value")
                                        ?: attrAnyNs(parser, "time-value")
                                        ?: attrAnyNs(parser, "boolean-value")
                                    cellFormula = attrAnyNs(parser, "formula")?.removePrefix("of:")
                                } else {
                                    colSpan = 1; rowSpan = 1; cellType = null; cellValueAttr = null; cellFormula = null
                                }
                                textBuf.setLength(0)
                            }
                            "p" -> if (inCell) {
                                inTextP = true
                                if (textBuf.isNotEmpty()) textBuf.append('\n')
                            }
                            "s" -> if (inTextP) {
                                val count = (attrAnyNs(parser, "c")?.toIntOrNull() ?: 1).coerceIn(1, 20)
                                repeat(count) { textBuf.append(' ') }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> if (inTextP) {
                        textBuf.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        when (tag) {
                            "p" -> inTextP = false
                            "table-cell", "covered-table-cell" -> if (inCell) {
                                inCell = false
                                val displayTxt = textBuf.toString().trim()
                                val numVal = if (cellType in setOf("float", "currency", "percentage")) {
                                    cellValueAttr?.toDoubleOrNull()
                                } else null
                                val strVal = when {
                                    displayTxt.isNotEmpty() -> displayTxt
                                    numVal != null -> formatDoubleClean(numVal)
                                    !cellValueAttr.isNullOrBlank() -> cellValueAttr!!
                                    else -> ""
                                }
                                if (strVal.isNotEmpty() || cellFormula != null || colSpan > 1 || rowSpan > 1) {
                                    val cellData = CellData(
                                        value = strVal,
                                        formula = cellFormula?.let { if (it.startsWith("=")) it else "=$it" },
                                        isNumeric = numVal != null || (cellType == "float" && strVal.toDoubleOrNull() != null),
                                        isBold = rowIdx == 0
                                    )
                                    val effectiveRepeat = min(colRepeat, MAX_COLS_PER_SHEET - colIdx)
                                    rowCellsBuffer.add(Triple(colIdx until (colIdx + effectiveRepeat), cellData, colSpan to rowSpan))
                                }
                                colIdx = min(MAX_COLS_PER_SHEET, colIdx + colRepeat)
                            }
                            "table-row" -> if (inRow) {
                                inRow = false
                                if (rowCellsBuffer.isEmpty()) {
                                    // Skip repeating empty trailing rows cleanly without inflating sheet dimensions
                                    rowIdx = min(MAX_ROWS_PER_SHEET, rowIdx + rowRepeat)
                                } else {
                                    val cappedRepeat = min(rowRepeat, min(500, MAX_ROWS_PER_SHEET - rowIdx))
                                    for (rOff in 0 until cappedRepeat) {
                                        val r = rowIdx + rOff
                                        for ((colRange, data, spans) in rowCellsBuffer) {
                                            for (c in colRange) {
                                                if (data != null) {
                                                    cells[cellKey(r, c)] = data
                                                    maxRow = max(maxRow, r + 1)
                                                    maxCol = max(maxCol, c + 1)
                                                }
                                                if ((spans.first > 1 || spans.second > 1) && c == colRange.first) {
                                                    merges.add(
                                                        MergedCellRegion(
                                                            r,
                                                            c,
                                                            r + spans.second - 1,
                                                            c + spans.first - 1
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (rowRepeat > cappedRepeat && rowIdx + rowRepeat >= MAX_ROWS_PER_SHEET) {
                                        truncated = true
                                    }
                                    rowIdx = min(MAX_ROWS_PER_SHEET, rowIdx + cappedRepeat)
                                }
                            }
                            "table" -> if (inTable) {
                                inTable = false
                                sheets.add(
                                    SheetData(
                                        name = sheetName,
                                        rowCount = maxRow.coerceAtLeast(1),
                                        colCount = maxCol.coerceAtLeast(1),
                                        cells = cells,
                                        mergedRegions = merges,
                                        wasTruncated = truncated
                                    )
                                )
                            }
                        }
                    }
                }
                ev = parser.next()
            }
        }

        if (sheets.isEmpty()) {
            return WorkbookData(emptyList(), "No worksheets found in this ODS spreadsheet.")
        }
        return WorkbookData(sheets)
    }

    // ═══════════════════════════════════════════════════════════════════════
    // DISGUISED HTML TABLE & SPREADSHEETML 2003 XML PARSERS
    // ═══════════════════════════════════════════════════════════════════════

    private fun parseHtmlTables(file: File): WorkbookData {
        val raw = readFullTextWithBom(file)
        val cleaned = raw
            .replace(Regex("(?is)<style\\b[^>]*>.*?</style>"), " ")
            .replace(Regex("(?is)<script\\b[^>]*>.*?</script>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), " ")

        val tableRegex = Regex("(?is)<table\\b[^>]*>(.*?)</table>")
        val rowRegex = Regex("(?is)<tr\\b[^>]*>(.*?)</tr>")
        val cellRegex = Regex("(?is)<(t[hd])\\b([^>]*)>(.*?)</t[hd]>")
        val colspanRegex = Regex("(?i)colspan\\s*=\\s*[\"']?(\\d+)")
        val rowspanRegex = Regex("(?i)rowspan\\s*=\\s*[\"']?(\\d+)")

        val tableMatches = tableRegex.findAll(cleaned).toList()
        val sheets = ArrayList<SheetData>()

        fun extractRows(chunk: String, sheetTitle: String): SheetData? {
            val cells = HashMap<Long, CellData>(128)
            val merges = ArrayList<MergedCellRegion>()
            val occupied = HashSet<Long>()
            var rIdx = 0
            var maxRow = 0
            var maxCol = 0

            for (rm in rowRegex.findAll(chunk)) {
                if (rIdx >= MAX_ROWS_PER_SHEET) break
                var cIdx = 0
                for (cm in cellRegex.findAll(rm.groupValues[1])) {
                    while (occupied.contains(cellKey(rIdx, cIdx))) cIdx++
                    if (cIdx >= MAX_COLS_PER_SHEET) break
                    val tagName = cm.groupValues[1].lowercase(Locale.US)
                    val attrs = cm.groupValues[2]
                    val innerHtml = cm.groupValues[3]
                    val cs = colspanRegex.find(attrs)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 32) ?: 1
                    val rs = rowspanRegex.find(attrs)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 64) ?: 1

                    val plainVal = decodeHtmlEntities(
                        innerHtml
                            .replace(Regex("(?i)<br\\s*/?>"), "\n")
                            .replace(Regex("<[^>]+>"), " ")
                    ).replace(Regex("[ \\t\\xA0]+"), " ").trim()

                    val isBold = tagName == "th" ||
                        innerHtml.contains("<b", ignoreCase = true) ||
                        innerHtml.contains("<strong", ignoreCase = true)

                    cells[cellKey(rIdx, cIdx)] = CellData(
                        value = plainVal,
                        isNumeric = plainVal.toDoubleOrNull() != null,
                        isBold = isBold
                    )
                    if (cs > 1 || rs > 1) {
                        merges.add(MergedCellRegion(rIdx, cIdx, rIdx + rs - 1, cIdx + cs - 1))
                        for (rr in rIdx until (rIdx + rs)) {
                            for (cc in cIdx until (cIdx + cs)) {
                                occupied.add(cellKey(rr, cc))
                            }
                        }
                    } else {
                        occupied.add(cellKey(rIdx, cIdx))
                    }
                    maxRow = max(maxRow, rIdx + rs)
                    maxCol = max(maxCol, cIdx + cs)
                    cIdx += cs
                }
                rIdx++
            }
            if (cells.isEmpty() && rIdx == 0) return null
            return SheetData(
                name = sheetTitle,
                rowCount = maxRow.coerceAtLeast(1),
                colCount = maxCol.coerceAtLeast(1),
                cells = cells,
                mergedRegions = merges
            )
        }

        if (tableMatches.isNotEmpty()) {
            tableMatches.forEachIndexed { idx, tm ->
                extractRows(
                    tm.groupValues[1],
                    if (tableMatches.size == 1) file.nameWithoutExtension.ifBlank { "Sheet1" } else "Table ${idx + 1}"
                )?.let { sheets.add(it) }
            }
        } else {
            extractRows(cleaned, file.nameWithoutExtension.ifBlank { "Sheet1" })?.let { sheets.add(it) }
        }

        if (sheets.isEmpty()) {
            return parseDelimited(file, '\t')
        }
        return WorkbookData(sheets)
    }

    private fun parseSpreadsheetMlXml(file: File): WorkbookData {
        val sheets = ArrayList<SheetData>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        file.inputStream().use { input ->
            parser.setInput(input, null)
            var sheetName = "Sheet1"
            var inWorksheet = false
            var cells = HashMap<Long, CellData>(128)
            var merges = ArrayList<MergedCellRegion>()
            var rowIdx = 0
            var colIdx = 0
            var maxRow = 0
            var maxCol = 0
            var inCell = false
            var cellFormula: String? = null
            var mergeAcross = 0
            var mergeDown = 0
            var dataType = "String"
            var cellText = ""

            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        when (tag) {
                            "Worksheet" -> {
                                inWorksheet = true
                                sheetName = attrAnyNs(parser, "Name")?.ifBlank { "Sheet${sheets.size + 1}" }
                                    ?: "Sheet${sheets.size + 1}"
                                cells = HashMap(128)
                                merges = ArrayList()
                                rowIdx = 0
                                maxRow = 0
                                maxCol = 0
                            }
                            "Row" -> if (inWorksheet && rowIdx < MAX_ROWS_PER_SHEET) {
                                val explicitR = attrAnyNs(parser, "Index")?.toIntOrNull()
                                if (explicitR != null && explicitR > 0) rowIdx = explicitR - 1
                                colIdx = 0
                            }
                            "Cell" -> if (inWorksheet && colIdx < MAX_COLS_PER_SHEET) {
                                inCell = true
                                val explicitC = attrAnyNs(parser, "Index")?.toIntOrNull()
                                if (explicitC != null && explicitC > 0) colIdx = explicitC - 1
                                cellFormula = attrAnyNs(parser, "Formula")
                                mergeAcross = attrAnyNs(parser, "MergeAcross")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                                mergeDown = attrAnyNs(parser, "MergeDown")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                                cellText = ""
                                dataType = "String"
                            }
                            "Data" -> if (inCell) {
                                dataType = attrAnyNs(parser, "Type") ?: "String"
                                cellText = runCatching { parser.nextText() }.getOrDefault("")
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (tag) {
                            "Cell" -> if (inCell) {
                                inCell = false
                                if (rowIdx < MAX_ROWS_PER_SHEET && colIdx < MAX_COLS_PER_SHEET) {
                                    val isNum = dataType.equals("Number", true) && cellText.toDoubleOrNull() != null
                                    val cleanVal = if (isNum) formatDoubleClean(cellText.toDouble()) else cellText
                                    if (cleanVal.isNotEmpty() || cellFormula != null) {
                                        cells[cellKey(rowIdx, colIdx)] = CellData(
                                            value = cleanVal,
                                            formula = cellFormula,
                                            isNumeric = isNum,
                                            isBold = rowIdx == 0
                                        )
                                        maxRow = max(maxRow, rowIdx + 1)
                                        maxCol = max(maxCol, colIdx + 1)
                                    }
                                    if (mergeAcross > 0 || mergeDown > 0) {
                                        merges.add(MergedCellRegion(rowIdx, colIdx, rowIdx + mergeDown, colIdx + mergeAcross))
                                    }
                                }
                                colIdx += 1 + mergeAcross
                            }
                            "Row" -> if (inWorksheet) {
                                rowIdx++
                            }
                            "Worksheet" -> if (inWorksheet) {
                                inWorksheet = false
                                sheets.add(
                                    SheetData(
                                        name = sheetName,
                                        rowCount = maxRow.coerceAtLeast(1),
                                        colCount = maxCol.coerceAtLeast(1),
                                        cells = cells,
                                        mergedRegions = merges
                                    )
                                )
                            }
                        }
                    }
                }
                ev = parser.next()
            }
        }
        if (sheets.isEmpty()) {
            return WorkbookData(emptyList(), "No worksheets found in XML spreadsheet.")
        }
        return WorkbookData(sheets)
    }

    private fun readFullTextWithBom(file: File): String {
        val bytes = file.readBytes()
        return when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            else -> String(bytes, Charsets.UTF_8)
        }
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'")
            .replace("&apos;", "'", ignoreCase = true)
            .replace(Regex("&#x([0-9a-fA-F]+);")) { m ->
                m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: ""
            }
            .replace(Regex("&#(\\d+);")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: ""
            }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // HELPERS
    // ═══════════════════════════════════════════════════════════════════════

    private fun parseCellRef(ref: String): Pair<Int, Int> {
        var col = 0
        var row = 0
        for (ch in ref) {
            when {
                ch in 'A'..'Z' -> col = col * 26 + (ch - 'A' + 1)
                ch in 'a'..'z' -> col = col * 26 + (ch - 'a' + 1)
                ch in '0'..'9' -> row = row * 10 + (ch - '0')
            }
        }
        return (row - 1).coerceAtLeast(0) to (col - 1).coerceAtLeast(0)
    }

    private fun parseMergeRange(ref: String?): MergedCellRegion? {
        if (ref.isNullOrBlank() || !ref.contains(':')) return null
        val parts = ref.split(':')
        if (parts.size != 2) return null
        val (r1, c1) = parseCellRef(parts[0])
        val (r2, c2) = parseCellRef(parts[1])
        return MergedCellRegion(min(r1, r2), min(c1, c2), maxOf(r1, r2), maxOf(c1, c2))
    }

    private fun looksLikeDateFormat(code: String): Boolean {
        val stripped = code.replace(Regex(""""[^"]*""""), "").replace(Regex("""\[[^\]]*]"""), "")
        return (stripped.contains("yy") || stripped.contains("dd") || stripped.contains("mmm") ||
            (stripped.contains("mm") && (stripped.contains("/") || stripped.contains("-") || stripped.contains("hh"))))
    }

    private fun formatExcelSerialDate(serial: Double, is1904: Boolean): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.clear()
        if (is1904) {
            cal.set(1904, Calendar.JANUARY, 1, 0, 0, 0)
            cal.add(Calendar.DAY_OF_YEAR, floor(serial).toInt())
        } else {
            // Excel 1900 leap-year bug adjustment for serials >= 60
            val days = floor(serial).toInt()
            val adjustedDays = if (days > 59) days - 1 else days
            cal.set(1899, Calendar.DECEMBER, 31, 0, 0, 0)
            cal.add(Calendar.DAY_OF_YEAR, adjustedDays)
        }
        val frac = serial - floor(serial)
        val totalSecs = (frac * 86400.0).roundToInt()
        cal.add(Calendar.SECOND, totalSecs)
        val hasTime = totalSecs > 0
        val fmt = if (hasTime) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        } else {
            SimpleDateFormat("yyyy-MM-dd", Locale.US)
        }
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(cal.time)
    }

    private fun formatDoubleClean(d: Double): String {
        if (d.isNaN() || d.isInfinite()) return ""
        val asLong = d.toLong()
        if (d == asLong.toDouble() && kotlin.math.abs(d) < 1e15) {
            return asLong.toString()
        }
        return DecimalFormat("#.######").format(d)
    }

    private fun parseXlsxArgb(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim().removePrefix("#")
        val argb = runCatching {
            when (clean.length) {
                8 -> Color.parseColor("#$clean")
                6 -> Color.parseColor("#FF$clean")
                else -> null
            }
        }.getOrNull() ?: return null
        // Skip transparent / unstyled black/white fills that come from empty defaults
        return if (Color.alpha(argb) == 0) null else argb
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

    private fun attrAnyNs(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val attrName = parser.getAttributeName(i)
            if (attrName == localName || attrName.endsWith(":$localName")) {
                return parser.getAttributeValue(i)
            }
        }
        return null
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
}
