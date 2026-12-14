package com.filo.filemanager.ui.office

import android.util.Base64
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.min
import kotlin.math.roundToInt

data class RichDocumentData(
    val formatLabel: String,
    val bodyHtml: String,
    val plainText: String,
    val wordCount: Int = 0,
    val errorMessage: String? = null
) {
    fun buildThemedHtml(isDark: Boolean, textZoomPercent: Int): String {
        val bg = if (isDark) "#111216" else "#FAF9F7"
        val cardBg = if (isDark) "#181A20" else "#FFFFFF"
        val text = if (isDark) "#EAECEF" else "#1D2025"
        val muted = if (isDark) "#A3AAB6" else "#5A6270"
        val border = if (isDark) "#2E333E" else "#DDE2EA"
        val tableHeaderBg = if (isDark) "#232732" else "#EFF3FA"
        val tableAltBg = if (isDark) "#15171D" else "#F8FAFD"
        val codeBg = if (isDark) "#222630" else "#F1F3F7"
        val quoteBg = if (isDark) "#1D2028" else "#F5F7FA"
        val accent = if (isDark) "#F28B6B" else "#D94F2B"

        val basePx = (15.5f * (textZoomPercent.coerceIn(70, 200) / 100f))
        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes"/>
            <style>
              :root { color-scheme: ${if (isDark) "dark" else "light"}; }
              * { box-sizing: border-box; }
              html, body {
                margin: 0;
                padding: 0;
                background-color: $bg;
                color: $text;
                font-family: -apple-system, BlinkMacSystemFont, "Roboto", "Noto Sans", sans-serif;
                font-size: ${"%.1f".format(Locale.US, basePx)}px;
                line-height: 1.58;
                word-wrap: break-word;
                overflow-wrap: anywhere;
                -webkit-text-size-adjust: 100%;
              }
              .doc-page {
                max-width: 820px;
                margin: 12px auto 48px auto;
                padding: 20px 18px 28px 18px;
                background-color: $cardBg;
                border-radius: 16px;
                border: 1px solid $border;
              }
              h1, h2, h3, h4, h5, h6 {
                color: $text;
                line-height: 1.28;
                margin: 0.9em 0 0.4em 0;
                font-weight: 700;
              }
              h1 { font-size: 1.65em; }
              h2 { font-size: 1.38em; }
              h3 { font-size: 1.18em; }
              h4 { font-size: 1.06em; }
              p {
                margin: 0.35em 0 0.6em 0;
              }
              ul, ol {
                margin: 0.4em 0 0.7em 0;
                padding-left: 1.55em;
              }
              li {
                margin: 0.22em 0;
              }
              blockquote {
                margin: 0.7em 0;
                padding: 0.6em 0.9em;
                border-left: 3px solid $accent;
                background: $quoteBg;
                border-radius: 0 8px 8px 0;
                color: $muted;
              }
              hr {
                border: none;
                border-top: 1px solid $border;
                margin: 1em 0;
              }
              img {
                max-width: 100%;
                height: auto;
                display: block;
                margin: 0.75em auto;
                border-radius: 8px;
              }
              .tbl-wrap {
                width: 100%;
                overflow-x: auto;
                margin: 0.8em 0;
                border-radius: 10px;
                border: 1px solid $border;
                -webkit-overflow-scrolling: touch;
              }
              table {
                width: 100%;
                border-collapse: collapse;
                min-width: 320px;
                font-size: 0.92em;
              }
              th, td {
                border: 1px solid $border;
                padding: 7px 10px;
                vertical-align: top;
                text-align: left;
              }
              tr:first-child td, th {
                background-color: $tableHeaderBg;
                font-weight: 600;
              }
              tr:nth-child(even) td {
                background-color: $tableAltBg;
              }
              code, pre {
                background-color: $codeBg;
                border-radius: 6px;
                font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
              }
              ${if (isDark) """
              /* Ensure hardcoded black/very-dark text stays legible in dark theme */
              [data-dark-safe="1"] { color: $text !important; }
              """ else ""}
            </style>
            </head>
            <body>
              <div class="doc-page">$bodyHtml</div>
            </body>
            </html>
        """.trimIndent()
    }
}

/**
 * Pure-Kotlin 100% offline parser converting .docx, .doc (OLE2 HWPF), .rtf, and .odt documents
 * into clean, sanitized semantic HTML with inline base64 images and structured tables.
 */
object RichDocumentParser {
    private const val MAX_INLINE_IMAGE_BYTES = 2 * 1024 * 1024
    private const val MAX_TOTAL_IMAGE_BYTES = 12 * 1024 * 1024

    fun parse(file: File): RichDocumentData {
        if (!file.exists() || !file.canRead()) {
            return RichDocumentData(
                formatLabel = "DOC",
                bodyHtml = "",
                plainText = "",
                errorMessage = "Document file is not accessible."
            )
        }
        val ext = file.extension.lowercase(Locale.US)
        return try {
            when (ext) {
                "docx" -> when {
                    looksLikeZip(file) -> parseZipRichDoc(file)
                    Ole2ContainerReader.isOle2Header(file) -> parseOle2Doc(file)
                    looksLikeRtf(file) -> parseRtf(file)
                    else -> parseMarkupOrPlainDoc(file, "DOCX")
                }
                "odt" -> when {
                    looksLikeZip(file) -> parseZipRichDoc(file)
                    Ole2ContainerReader.isOle2Header(file) -> parseOle2Doc(file)
                    looksLikeRtf(file) -> parseRtf(file)
                    else -> parseMarkupOrPlainDoc(file, "ODT")
                }
                "rtf" -> when {
                    looksLikeRtf(file) -> parseRtf(file)
                    Ole2ContainerReader.isOle2Header(file) -> parseOle2Doc(file)
                    looksLikeZip(file) -> parseZipRichDoc(file)
                    else -> parseMarkupOrPlainDoc(file, "RTF")
                }
                "doc" -> {
                    when {
                        Ole2ContainerReader.isOle2Header(file) -> parseOle2Doc(file)
                        looksLikeRtf(file) -> parseRtf(file)
                        looksLikeZip(file) -> parseZipRichDoc(file)
                        else -> parseMarkupOrPlainDoc(file, "DOC")
                    }
                }
                else -> {
                    when {
                        Ole2ContainerReader.isOle2Header(file) -> parseOle2Doc(file)
                        looksLikeRtf(file) -> parseRtf(file)
                        looksLikeZip(file) -> parseZipRichDoc(file)
                        else -> parseMarkupOrPlainDoc(file, ext.uppercase(Locale.US).ifBlank { "DOC" })
                    }
                }
            }
        } catch (t: Throwable) {
            android.util.Log.e("RichDocumentParser", "Failed to parse ${file.name}", t)
            RichDocumentData(
                formatLabel = ext.uppercase(Locale.US).ifBlank { "DOC" },
                bodyHtml = "",
                plainText = "",
                errorMessage = when {
                    t.message?.contains("encrypt", ignoreCase = true) == true ||
                        t.message?.contains("password", ignoreCase = true) == true ->
                        "This document is password-protected or encrypted."
                    else -> t.localizedMessage ?: "Unable to parse document."
                }
            )
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // DOCX (OOXML WORDPROCESSINGML)
    // ═══════════════════════════════════════════════════════════════════════

    private data class DocxStyleDef(
        val basedOn: String? = null,
        val outlineLevel: Int? = null,
        val isHeadingName: Int? = null,
        val align: String? = null,
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val fontSizePt: Float? = null,
        val colorHex: String? = null
    )

    private data class DocxNumLevel(
        val ordered: Boolean,
        val fmt: String
    )

    private fun parseDocx(file: File): RichDocumentData {
        return ZipFile(file).use { zip ->
            if (zip.getEntry("EncryptedPackage") != null || zip.getEntry("EncryptionInfo") != null) {
                return RichDocumentData("DOCX", "", "", errorMessage = "This DOCX file is encrypted or password-protected.")
            }
            val docEntry = zip.getEntry("word/document.xml")
                ?: return RichDocumentData("DOCX", "", "", errorMessage = "Missing document body in DOCX archive.")

            val rels = parseRels(zip, "word/_rels/document.xml.rels")
            val styles = parseDocxStyles(zip)
            val numbering = parseDocxNumbering(zip)

            val html = StringBuilder(4096)
            val plain = StringBuilder(2048)
            var totalImgBytes = 0
            val listStack = ArrayList<Pair<Int, Boolean>>() // (ilvl, isOrdered)

            fun closeListsTo(targetDepth: Int) {
                while (listStack.size > targetDepth) {
                    val (_, ordered) = listStack.removeAt(listStack.lastIndex)
                    html.append(if (ordered) "</ol>" else "</ul>")
                }
            }

            fun openListIfNeeded(ilvl: Int, ordered: Boolean) {
                val desiredDepth = ilvl + 1
                if (listStack.size > desiredDepth) {
                    closeListsTo(desiredDepth)
                }
                if (listStack.size == desiredDepth && listStack.lastOrNull()?.second != ordered) {
                    closeListsTo(desiredDepth - 1)
                }
                while (listStack.size < desiredDepth) {
                    html.append(if (ordered) "<ol>" else "<ul>")
                    listStack.add(listStack.size to ordered)
                }
            }

            fun loadInlineImageHtml(embedId: String): String? {
                if (totalImgBytes >= MAX_TOTAL_IMAGE_BYTES) return null
                val target = rels[embedId] ?: return null
                if (target.startsWith("http://", true) || target.startsWith("https://", true)) return null
                val entryPath = resolveWordPath(target)
                val entry = zip.getEntry(entryPath) ?: return null
                if (entry.size > MAX_INLINE_IMAGE_BYTES) return null
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                if (bytes.isEmpty() || bytes.size > MAX_INLINE_IMAGE_BYTES) return null
                totalImgBytes += bytes.size
                val mime = guessImageMime(entryPath)
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                return "<img src=\"data:$mime;base64,$b64\" alt=\"image\"/>"
            }

            zip.getInputStream(docEntry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")

                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        val tag = parser.name?.substringAfter(':') ?: ""
                        when (tag) {
                            "p" -> {
                                val rendered = parseDocxParagraph(parser, styles, numbering, ::loadInlineImageHtml)
                                if (rendered.numId != null) {
                                    openListIfNeeded(rendered.ilvl, rendered.isOrdered)
                                    html.append("<li").append(rendered.styleAttr).append(">")
                                        .append(rendered.innerHtml.ifBlank { "&nbsp;" })
                                        .append("</li>\n")
                                } else {
                                    closeListsTo(0)
                                    if (rendered.hasBottomBorder && rendered.plainText.isBlank()) {
                                        html.append("<hr/>\n")
                                    } else if (rendered.innerHtml.isNotBlank()) {
                                        val hLvl = rendered.headingLevel?.coerceIn(1, 6)
                                        val el = if (hLvl != null) "h$hLvl" else "p"
                                        html.append("<$el").append(rendered.styleAttr).append(">")
                                            .append(rendered.innerHtml)
                                            .append("</$el>\n")
                                    } else {
                                        html.append("<p>&nbsp;</p>\n")
                                    }
                                }
                                if (rendered.plainText.isNotBlank()) {
                                    if (plain.isNotEmpty()) plain.append('\n')
                                    plain.append(rendered.plainText)
                                }
                            }
                            "tbl" -> {
                                closeListsTo(0)
                                val tblHtml = parseDocxTable(parser, styles, numbering, ::loadInlineImageHtml, plain)
                                html.append(tblHtml)
                            }
                        }
                    }
                    ev = parser.next()
                }
                closeListsTo(0)
            }

            val bodyStr = html.toString().ifBlank { "<p><em>Empty document</em></p>" }
            val plainStr = plain.toString().trim()
            val words = if (plainStr.isBlank()) 0 else plainStr.split(Regex("\\s+")).size
            RichDocumentData("DOCX", bodyStr, plainStr, wordCount = words)
        }
    }

    private data class RenderedDocxParagraph(
        val innerHtml: String,
        val plainText: String,
        val headingLevel: Int?,
        val styleAttr: String,
        val numId: String?,
        val ilvl: Int,
        val isOrdered: Boolean,
        val hasBottomBorder: Boolean
    )

    private fun resolveStyle(styles: Map<String, DocxStyleDef>, styleId: String?): DocxStyleDef {
        if (styleId.isNullOrBlank()) return DocxStyleDef()
        val chain = ArrayList<DocxStyleDef>()
        var curId: String? = styleId
        var guard = 0
        while (curId != null && guard++ < 10) {
            val s = styles[curId] ?: break
            chain.add(s)
            curId = s.basedOn
        }
        var res = DocxStyleDef()
        for (s in chain.asReversed()) {
            res = DocxStyleDef(
                basedOn = s.basedOn,
                outlineLevel = s.outlineLevel ?: res.outlineLevel,
                isHeadingName = s.isHeadingName ?: res.isHeadingName,
                align = s.align ?: res.align,
                bold = s.bold ?: res.bold,
                italic = s.italic ?: res.italic,
                fontSizePt = s.fontSizePt ?: res.fontSizePt,
                colorHex = s.colorHex ?: res.colorHex
            )
        }
        return res
    }

    private fun parseDocxParagraph(
        parser: XmlPullParser,
        styles: Map<String, DocxStyleDef>,
        numbering: Map<String, Map<Int, DocxNumLevel>>,
        imageHtmlProvider: (String) -> String?
    ): RenderedDocxParagraph {
        var styleId: String? = null
        var align: String? = null
        var spaceBeforePt: Float? = null
        var spaceAfterPt: Float? = null
        var lineSpacingMult: Float? = null
        var leftIndentPt: Float? = null
        var bgHex: String? = null
        var hasBottomBorder = false
        var numId: String? = null
        var ilvl = 0

        val inner = StringBuilder()
        val plain = StringBuilder()

        var inPPr = false
        var inR = false
        var inRPr = false
        var bold: Boolean? = null
        var italic: Boolean? = null
        var underline = false
        var strike = false
        var vertAlign: String? = null
        var sizePt: Float? = null
        var colorHex: String? = null
        var highlightColor: String? = null
        var fontFamily: String? = null
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "pPr" -> { inPPr = true; depth++ }
                        "pStyle" -> {
                            if (inPPr) styleId = attrVal(parser, "val")
                            depth++
                        }
                        "jc" -> {
                            if (inPPr) {
                                align = when (attrVal(parser, "val")) {
                                    "center" -> "center"
                                    "right", "end" -> "right"
                                    "both", "distribute" -> "justify"
                                    else -> "left"
                                }
                            }
                            depth++
                        }
                        "spacing" -> {
                            if (inPPr) {
                                attrVal(parser, "before")?.toFloatOrNull()?.let { spaceBeforePt = it / 20f }
                                attrVal(parser, "after")?.toFloatOrNull()?.let { spaceAfterPt = it / 20f }
                                val rule = attrVal(parser, "lineRule")
                                attrVal(parser, "line")?.toFloatOrNull()?.let { ln ->
                                    if (rule == null || rule == "auto") {
                                        lineSpacingMult = (ln / 240f).coerceIn(1.0f, 2.2f)
                                    }
                                }
                            }
                            depth++
                        }
                        "ind" -> {
                            if (inPPr) {
                                attrVal(parser, "left")?.toFloatOrNull()?.let { leftIndentPt = (it / 20f).coerceIn(0f, 180f) }
                                    ?: attrVal(parser, "start")?.toFloatOrNull()?.let { leftIndentPt = (it / 20f).coerceIn(0f, 180f) }
                            }
                            depth++
                        }
                        "shd" -> {
                            if (inPPr && bgHex == null) {
                                val fill = attrVal(parser, "fill")
                                if (!fill.isNullOrBlank() && !fill.equals("auto", true)) bgHex = fill
                            }
                            depth++
                        }
                        "bottom" -> {
                            if (inPPr) {
                                val v = attrVal(parser, "val")
                                if (!v.isNullOrBlank() && v != "none" && v != "nil") hasBottomBorder = true
                            }
                            depth++
                        }
                        "numId" -> {
                            if (inPPr) numId = attrVal(parser, "val")?.takeIf { it != "0" }
                            depth++
                        }
                        "ilvl" -> {
                            if (inPPr) ilvl = (attrVal(parser, "val")?.toIntOrNull() ?: 0).coerceIn(0, 6)
                            depth++
                        }
                        "r" -> {
                            inR = true
                            bold = null; italic = null; underline = false; strike = false
                            vertAlign = null; sizePt = null; colorHex = null; highlightColor = null; fontFamily = null
                            depth++
                        }
                        "rPr" -> {
                            if (inR) inRPr = true
                            depth++
                        }
                        "b" -> {
                            if (inRPr) {
                                val v = attrVal(parser, "val")
                                bold = v == null || (v != "0" && !v.equals("false", true))
                            }
                            depth++
                        }
                        "i" -> {
                            if (inRPr) {
                                val v = attrVal(parser, "val")
                                italic = v == null || (v != "0" && !v.equals("false", true))
                            }
                            depth++
                        }
                        "u" -> {
                            if (inRPr) {
                                val v = attrVal(parser, "val")
                                underline = v == null || (v != "none" && v != "0")
                            }
                            depth++
                        }
                        "strike", "dstrike" -> {
                            if (inRPr) {
                                val v = attrVal(parser, "val")
                                strike = v == null || (v != "0" && !v.equals("false", true))
                            }
                            depth++
                        }
                        "vertAlign" -> {
                            if (inRPr) vertAlign = attrVal(parser, "val")
                            depth++
                        }
                        "sz" -> {
                            if (inRPr) {
                                attrVal(parser, "val")?.toFloatOrNull()?.let { sizePt = (it / 2f).coerceIn(7f, 72f) }
                            }
                            depth++
                        }
                        "color" -> {
                            if (inRPr) {
                                val v = attrVal(parser, "val")
                                if (!v.isNullOrBlank() && !v.equals("auto", true)) colorHex = v
                            }
                            depth++
                        }
                        "highlight" -> {
                            if (inRPr) highlightColor = mapWordHighlightColor(attrVal(parser, "val"))
                            depth++
                        }
                        "rFonts" -> {
                            if (inRPr) {
                                val f = attrVal(parser, "ascii") ?: attrVal(parser, "hAnsi")
                                if (!f.isNullOrBlank()) fontFamily = mapCssFont(f)
                            }
                            depth++
                        }
                        "t" -> {
                            val txt = runCatching { parser.nextText() }.getOrDefault("")
                            if (txt.isNotEmpty()) {
                                val st = resolveStyle(styles, styleId)
                                val isB = bold ?: st.bold ?: false
                                val isI = italic ?: st.italic ?: false
                                val finalSize = sizePt ?: st.fontSizePt
                                val finalColor = colorHex ?: st.colorHex
                                inner.append(
                                    wrapStyledText(
                                        text = txt,
                                        bold = isB,
                                        italic = isI,
                                        underline = underline,
                                        strike = strike,
                                        vertAlign = vertAlign,
                                        sizePt = finalSize,
                                        colorHex = finalColor,
                                        highlightBg = highlightColor,
                                        fontFamily = fontFamily
                                    )
                                )
                                plain.append(txt)
                            }
                        }
                        "tab" -> {
                            inner.append("&nbsp;&nbsp;&nbsp;&nbsp;")
                            plain.append('\t')
                            depth++
                        }
                        "br" -> {
                            inner.append("<br/>")
                            plain.append('\n')
                            depth++
                        }
                        "blip" -> {
                            val embedId = attrAnyNs(parser, "embed")
                            if (embedId != null) {
                                imageHtmlProvider(embedId)?.let { inner.append(it) }
                            }
                            depth++
                        }
                        "imagedata" -> {
                            val relId = attrAnyNs(parser, "id")
                            if (relId != null) {
                                imageHtmlProvider(relId)?.let { inner.append(it) }
                            }
                            depth++
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "pPr" -> inPPr = false
                        "rPr" -> inRPr = false
                        "r" -> inR = false
                    }
                    depth--
                }
            }
        }

        val st = resolveStyle(styles, styleId)
        val headingLevel = st.isHeadingName ?: st.outlineLevel?.let { it + 1 }?.takeIf { it in 1..6 }
        val finalAlign = align ?: st.align

        val cssParts = ArrayList<String>()
        if (!finalAlign.isNullOrBlank()) cssParts.add("text-align:$finalAlign")
        if (spaceBeforePt != null && spaceBeforePt > 0f) cssParts.add("margin-top:${"%.1f".format(Locale.US, spaceBeforePt)}pt")
        if (spaceAfterPt != null) cssParts.add("margin-bottom:${"%.1f".format(Locale.US, spaceAfterPt)}pt")
        if (lineSpacingMult != null) cssParts.add("line-height:${"%.2f".format(Locale.US, lineSpacingMult)}")
        if (numId == null && leftIndentPt != null && leftIndentPt > 0f) {
            cssParts.add("margin-left:${"%.1f".format(Locale.US, leftIndentPt)}pt")
        }
        val cleanBg = normalizeHex6(bgHex)
        if (cleanBg != null) cssParts.add("background-color:#$cleanBg;padding:4px 8px;border-radius:6px")
        if (hasBottomBorder) cssParts.add("border-bottom:1px solid #9AA4B2;padding-bottom:4px")
        val styleAttr = if (cssParts.isEmpty()) "" else " style=\"${cssParts.joinToString(";")}\""

        val numLvl = numId?.let { numbering[it]?.get(ilvl) ?: numbering[it]?.get(0) }
        val isOrdered = numLvl?.ordered == true

        return RenderedDocxParagraph(
            innerHtml = inner.toString(),
            plainText = plain.toString(),
            headingLevel = headingLevel,
            styleAttr = styleAttr,
            numId = numId,
            ilvl = ilvl,
            isOrdered = isOrdered,
            hasBottomBorder = hasBottomBorder
        )
    }

    private data class DocxTableCell(
        val html: String,
        val colSpan: Int,
        val rowSpan: Int,
        val isVMergeContinue: Boolean,
        val fillHex: String?
    )

    private fun parseDocxTable(
        parser: XmlPullParser,
        styles: Map<String, DocxStyleDef>,
        numbering: Map<String, Map<Int, DocxNumLevel>>,
        imageHtmlProvider: (String) -> String?,
        plainCollector: StringBuilder
    ): String {
        val colWidthsPct = ArrayList<Float>()
        val rawRows = ArrayList<MutableList<DocxTableCell>>()
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "gridCol" -> {
                            attrVal(parser, "w")?.toFloatOrNull()?.let { colWidthsPct.add(it) }
                            depth++
                        }
                        "tr" -> {
                            val rowCells = parseDocxTableRow(parser, styles, numbering, imageHtmlProvider, plainCollector)
                            rawRows.add(rowCells.toMutableList())
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }

        if (rawRows.isEmpty()) return ""

        // Resolve vertical cell merges (vMerge) into rowspan
        val colCount = rawRows.maxOf { row -> row.sumOf { it.colSpan } }.coerceAtLeast(1)
        val grid = Array(rawRows.size) { arrayOfNulls<DocxTableCell>(colCount) }
        for (r in rawRows.indices) {
            var c = 0
            for (cell in rawRows[r]) {
                while (c < colCount && grid[r][c] != null) c++
                if (c < colCount) {
                    grid[r][c] = cell
                    c += cell.colSpan
                }
            }
        }
        for (c in 0 until colCount) {
            var anchorRow = -1
            for (r in rawRows.indices) {
                val cell = grid[r][c] ?: continue
                if (cell.isVMergeContinue && anchorRow >= 0) {
                    val anchor = grid[anchorRow][c]
                    if (anchor != null) {
                        grid[anchorRow][c] = anchor.copy(rowSpan = anchor.rowSpan + 1)
                    }
                } else if (!cell.isVMergeContinue) {
                    anchorRow = r
                }
            }
        }

        val totalGridW = colWidthsPct.sum().takeIf { it > 0f }
        val sb = StringBuilder("<div class=\"tbl-wrap\"><table>\n")
        if (totalGridW != null && colWidthsPct.isNotEmpty()) {
            sb.append("<colgroup>")
            for (w in colWidthsPct) {
                val pct = (w / totalGridW) * 100f
                sb.append("<col style=\"width:${"%.1f".format(Locale.US, pct)}%\"/>")
            }
            sb.append("</colgroup>\n")
        }

        for (r in rawRows.indices) {
            sb.append("<tr>")
            for (c in 0 until colCount) {
                val cell = grid[r][c] ?: continue
                if (cell.isVMergeContinue) continue
                sb.append("<td")
                if (cell.colSpan > 1) sb.append(" colspan=\"${cell.colSpan}\"")
                if (cell.rowSpan > 1) sb.append(" rowspan=\"${cell.rowSpan}\"")
                val fill = normalizeHex6(cell.fillHex)
                if (fill != null) {
                    val darkSafe = isVeryDarkColor(fill)
                    val extra = if (darkSafe) ";color:#FFFFFF" else ""
                    sb.append(" style=\"background-color:#$fill$extra\"")
                }
                sb.append(">").append(cell.html.ifBlank { "&nbsp;" }).append("</td>")
            }
            sb.append("</tr>\n")
        }
        sb.append("</table></div>\n")
        return sb.toString()
    }

    private fun parseDocxTableRow(
        parser: XmlPullParser,
        styles: Map<String, DocxStyleDef>,
        numbering: Map<String, Map<Int, DocxNumLevel>>,
        imageHtmlProvider: (String) -> String?,
        plainCollector: StringBuilder
    ): List<DocxTableCell> {
        val cells = ArrayList<DocxTableCell>()
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    if (tag == "tc") {
                        cells.add(parseDocxTableCell(parser, styles, numbering, imageHtmlProvider, plainCollector))
                    } else {
                        depth++
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }
        return cells
    }

    private fun parseDocxTableCell(
        parser: XmlPullParser,
        styles: Map<String, DocxStyleDef>,
        numbering: Map<String, Map<Int, DocxNumLevel>>,
        imageHtmlProvider: (String) -> String?,
        plainCollector: StringBuilder
    ): DocxTableCell {
        var colSpan = 1
        var isVMergeContinue = false
        var fillHex: String? = null
        var inTcPr = false
        val cellHtml = StringBuilder()
        var depth = 1

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "tcPr" -> { inTcPr = true; depth++ }
                        "gridSpan" -> {
                            if (inTcPr) colSpan = attrVal(parser, "val")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                            depth++
                        }
                        "vMerge" -> {
                            if (inTcPr) {
                                val v = attrVal(parser, "val")
                                isVMergeContinue = v == null || !v.equals("restart", true)
                            }
                            depth++
                        }
                        "shd" -> {
                            if (inTcPr && fillHex == null) {
                                val f = attrVal(parser, "fill")
                                if (!f.isNullOrBlank() && !f.equals("auto", true)) fillHex = f
                            }
                            depth++
                        }
                        "p" -> {
                            val p = parseDocxParagraph(parser, styles, numbering, imageHtmlProvider)
                            if (p.innerHtml.isNotBlank()) {
                                if (cellHtml.isNotEmpty()) cellHtml.append("<br/>")
                                cellHtml.append(p.innerHtml)
                            }
                            if (p.plainText.isNotBlank()) {
                                if (plainCollector.isNotEmpty()) plainCollector.append(' ')
                                plainCollector.append(p.plainText)
                            }
                        }
                        "tbl" -> {
                            cellHtml.append(parseDocxTable(parser, styles, numbering, imageHtmlProvider, plainCollector))
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == "tcPr") inTcPr = false
                    depth--
                }
            }
        }
        return DocxTableCell(cellHtml.toString(), colSpan, 1, isVMergeContinue, fillHex)
    }

    private fun parseDocxStyles(zip: ZipFile): Map<String, DocxStyleDef> {
        val entry = zip.getEntry("word/styles.xml") ?: return emptyMap()
        val map = HashMap<String, DocxStyleDef>()
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                var curId: String? = null
                var basedOn: String? = null
                var outlineLvl: Int? = null
                var headingByName: Int? = null
                var align: String? = null
                var bold: Boolean? = null
                var italic: Boolean? = null
                var sizePt: Float? = null
                var colorHex: String? = null
                var inRPr = false
                var inPPr = false

                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> {
                            when (tag) {
                                "style" -> {
                                    curId = attrVal(parser, "styleId")
                                    basedOn = null; outlineLvl = null; headingByName = null
                                    align = null; bold = null; italic = null; sizePt = null; colorHex = null
                                }
                                "name" -> if (curId != null) {
                                    val n = attrVal(parser, "val")?.lowercase(Locale.US) ?: ""
                                    headingByName = when {
                                        n == "title" -> 1
                                        n == "subtitle" -> 2
                                        n.startsWith("heading ") -> n.removePrefix("heading ").trim().toIntOrNull()?.coerceIn(1, 6)
                                        else -> headingByName
                                    }
                                }
                                "basedOn" -> if (curId != null) basedOn = attrVal(parser, "val")
                                "pPr" -> if (curId != null) inPPr = true
                                "rPr" -> if (curId != null) inRPr = true
                                "outlineLvl" -> if (inPPr) outlineLvl = attrVal(parser, "val")?.toIntOrNull()
                                "jc" -> if (inPPr) {
                                    align = when (attrVal(parser, "val")) {
                                        "center" -> "center"
                                        "right", "end" -> "right"
                                        "both" -> "justify"
                                        else -> "left"
                                    }
                                }
                                "b" -> if (inRPr) {
                                    val v = attrVal(parser, "val")
                                    bold = v == null || (v != "0" && !v.equals("false", true))
                                }
                                "i" -> if (inRPr) {
                                    val v = attrVal(parser, "val")
                                    italic = v == null || (v != "0" && !v.equals("false", true))
                                }
                                "sz" -> if (inRPr) {
                                    attrVal(parser, "val")?.toFloatOrNull()?.let { sizePt = it / 2f }
                                }
                                "color" -> if (inRPr) {
                                    val v = attrVal(parser, "val")
                                    if (!v.isNullOrBlank() && !v.equals("auto", true)) colorHex = v
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (tag) {
                                "pPr" -> inPPr = false
                                "rPr" -> inRPr = false
                                "style" -> if (curId != null) {
                                    map[curId!!] = DocxStyleDef(
                                        basedOn = basedOn,
                                        outlineLevel = outlineLvl,
                                        isHeadingName = headingByName,
                                        align = align,
                                        bold = bold,
                                        italic = italic,
                                        fontSizePt = sizePt,
                                        colorHex = colorHex
                                    )
                                    curId = null
                                }
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        return map
    }

    private fun parseDocxNumbering(zip: ZipFile): Map<String, Map<Int, DocxNumLevel>> {
        val entry = zip.getEntry("word/numbering.xml") ?: return emptyMap()
        val abstractMap = HashMap<String, MutableMap<Int, DocxNumLevel>>()
        val numToAbstract = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                var curAbsId: String? = null
                var curNumId: String? = null
                var curLvl: Int = 0
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> {
                            when (tag) {
                                "abstractNum" -> curAbsId = attrVal(parser, "abstractNumId")
                                "lvl" -> if (curAbsId != null) curLvl = attrVal(parser, "ilvl")?.toIntOrNull() ?: 0
                                "numFmt" -> if (curAbsId != null) {
                                    val fmt = attrVal(parser, "val") ?: "bullet"
                                    val ordered = fmt != "bullet" && fmt != "none"
                                    abstractMap.getOrPut(curAbsId!!) { HashMap() }[curLvl] = DocxNumLevel(ordered, fmt)
                                }
                                "num" -> curNumId = attrVal(parser, "numId")
                                "abstractNumId" -> if (curNumId != null) {
                                    attrVal(parser, "val")?.let { numToAbstract[curNumId!!] = it }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (tag == "abstractNum") curAbsId = null
                            if (tag == "num") curNumId = null
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        val resolved = HashMap<String, Map<Int, DocxNumLevel>>()
        numToAbstract.forEach { (numId, absId) ->
            abstractMap[absId]?.let { resolved[numId] = it }
        }
        return resolved
    }

    private fun parseRels(zip: ZipFile, relsPath: String): Map<String, String> {
        val entry = zip.getEntry(relsPath) ?: return emptyMap()
        val map = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && (parser.name?.substringAfter(':') == "Relationship")) {
                        val id = parser.getAttributeValue(null, "Id")
                        val target = parser.getAttributeValue(null, "Target")
                        if (!id.isNullOrBlank() && !target.isNullOrBlank()) map[id] = target
                    }
                    ev = parser.next()
                }
            }
        }
        return map
    }

    private fun resolveWordPath(target: String): String {
        val clean = target.removePrefix("/")
        return if (clean.startsWith("word/")) clean else "word/$clean"
    }

    // ═══════════════════════════════════════════════════════════════════════
    // LEGACY BINARY .DOC (OLE2 HWPF PIECE TABLE)
    // ═══════════════════════════════════════════════════════════════════════

    private fun parseOle2Doc(file: File): RichDocumentData {
        Ole2ContainerReader.open(file).use { ole ->
            if (ole.hasEntry("EncryptedPackage") || ole.hasEntry("EncryptionInfo")) {
                return RichDocumentData("DOC", "", "", errorMessage = "This DOC file is encrypted or password-protected.")
            }
            val wordBytes = ole.readStream("WordDocument")
                ?: return RichDocumentData("DOC", "", "", errorMessage = "Missing WordDocument stream in .doc file.")
            if (wordBytes.size < 512) {
                return RichDocumentData("DOC", "", "", errorMessage = "Corrupted .doc header.")
            }
            val fib = ByteBuffer.wrap(wordBytes).order(ByteOrder.LITTLE_ENDIAN)
            val flags = fib.getShort(10).toInt() and 0xFFFF
            if ((flags and 0x0100) != 0) {
                return RichDocumentData("DOC", "", "", errorMessage = "This DOC file is encrypted or password-protected.")
            }
            val nFib = fib.getShort(2).toInt() and 0xFFFF
            val tableName = if ((flags and 0x0200) != 0) "1Table" else "0Table"
            val tableBytes = ole.readStream(tableName)

            val ccpText = if (wordBytes.size >= 0x50) fib.getInt(0x4C) else 0
            val fcClx = if (wordBytes.size >= 0x1AA) fib.getInt(0x1A2) else -1
            val lcbClx = if (wordBytes.size >= 0x1AA) fib.getInt(0x1A6) else 0

            val extractedFromPieces = if (nFib >= 193 && tableBytes != null && fcClx >= 0 && lcbClx > 0 && fcClx + lcbClx <= tableBytes.size) {
                extractDocTextFromPieceTable(wordBytes, tableBytes, fcClx, lcbClx, ccpText)
            } else {
                ""
            }

            val extractedFromWord95 = if (extractedFromPieces.isBlank() && wordBytes.size >= 0x20) {
                val fcMin = fib.getInt(0x18)
                val fcMac = fib.getInt(0x1C)
                if (fcMin in 512 until fcMac && fcMac <= wordBytes.size) {
                    val cp1252 = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
                    String(wordBytes, fcMin, fcMac - fcMin, cp1252)
                } else {
                    ""
                }
            } else {
                ""
            }

            val rawText = when {
                extractedFromPieces.isNotBlank() -> extractedFromPieces
                extractedFromWord95.isNotBlank() -> extractedFromWord95
                else -> extractPrintableTextRuns(wordBytes)
            }

            if (rawText.isBlank()) {
                return RichDocumentData("DOC", "", "", errorMessage = "No readable text found in this .doc file.")
            }
            return convertHwpfTextToHtml(rawText)
        }
    }

    private fun extractDocTextFromPieceTable(
        wordBytes: ByteArray,
        tableBytes: ByteArray,
        fcClx: Int,
        lcbClx: Int,
        ccpText: Int
    ): String {
        var pos = fcClx
        val end = fcClx + lcbClx
        // Skip optional Prc blocks (clxt == 0x01)
        while (pos < end) {
            val clxt = tableBytes[pos].toInt() and 0xFF
            if (clxt == 0x01) {
                if (pos + 3 > end) return ""
                val cbGrpprl = ByteBuffer.wrap(tableBytes, pos + 1, 2).slice().order(ByteOrder.LITTLE_ENDIAN).getShort(0).toInt() and 0xFFFF
                pos += 3 + cbGrpprl
            } else if (clxt == 0x02) {
                pos += 1
                break
            } else {
                return ""
            }
        }
        if (pos + 4 > end) return ""
        val lcb = ByteBuffer.wrap(tableBytes, pos, 4).slice().order(ByteOrder.LITTLE_ENDIAN).getInt(0)
        pos += 4
        if (lcb <= 0 || pos + lcb > tableBytes.size) return ""

        // PlcPcd: (n + 1) 4-byte CPs followed by n 8-byte PCDs -> lcb = 4*(n+1) + 8*n = 12*n + 4
        val n = (lcb - 4) / 12
        if (n <= 0) return ""

        val pcdBuf = ByteBuffer.wrap(tableBytes, pos, lcb).slice().order(ByteOrder.LITTLE_ENDIAN)
        val cpTable = IntArray(n + 1) { idx -> pcdBuf.getInt(idx * 4) }
        val pcdBase = (n + 1) * 4
        val cp1252 = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)

        val sb = StringBuilder()
        val maxCp = if (ccpText > 0) ccpText else cpTable.last()
        for (i in 0 until n) {
            val cpStart = cpTable[i]
            val cpEnd = min(cpTable[i + 1], maxCp)
            if (cpStart >= maxCp || cpEnd <= cpStart) break
            val charCount = cpEnd - cpStart

            val pcdOffset = pcdBase + i * 8
            val fcRaw = pcdBuf.getInt(pcdOffset + 2)
            val isCompressed = (fcRaw and 0x40000000) != 0
            val fc = fcRaw and 0x3FFFFFFF

            if (isCompressed) {
                val byteStart = fc ushr 1
                if (byteStart in 0 until wordBytes.size) {
                    val safeLen = min(charCount, wordBytes.size - byteStart)
                    if (safeLen > 0) sb.append(String(wordBytes, byteStart, safeLen, cp1252))
                }
            } else {
                val byteStart = fc
                if (byteStart in 0 until wordBytes.size) {
                    val availEven = ((wordBytes.size - byteStart) / 2) * 2
                    val safeLen = min(charCount * 2, availEven)
                    if (safeLen > 0) sb.append(String(wordBytes, byteStart, safeLen, Charsets.UTF_16LE))
                }
            }
        }
        return sb.toString()
    }

    private fun extractPrintableTextRuns(bytes: ByteArray): String {
        val cp1252 = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
        val sb = StringBuilder()
        var run = StringBuilder()
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v in 32..126 || v == 10 || v == 13 || v == 9) {
                run.append(v.toChar())
            } else {
                if (run.length >= 6) {
                    sb.append(run).append('\n')
                }
                run = StringBuilder()
            }
        }
        if (run.length >= 6) sb.append(run)
        val asciiRes = sb.toString().trim()
        if (asciiRes.length >= 12) return asciiRes

        // Try UTF-16LE scan for Unicode .doc chunks
        val u16 = StringBuilder()
        val chunk = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val ch = ((bytes[i + 1].toInt() and 0xFF) shl 8) or (bytes[i].toInt() and 0xFF)
            if (ch in 32..126 || ch == 13 || ch == 10 || ch == 9) {
                chunk.append(ch.toChar())
            } else {
                if (chunk.length >= 4) u16.append(chunk).append('\n')
                chunk.clear()
            }
            i += 2
        }
        if (chunk.length >= 4) u16.append(chunk)
        return u16.toString().ifBlank { String(bytes, cp1252).filter { it.code >= 32 || it == '\n' } }.trim()
    }

    private fun convertHwpfTextToHtml(raw: String): RichDocumentData {
        // Strip field instruction blocks (\u0013 ... \u0014 <display> \u0015)
        val stripped = StringBuilder(raw.length)
        var inFieldCode = false
        for (ch in raw) {
            when (ch) {
                '\u0013' -> inFieldCode = true
                '\u0014' -> inFieldCode = false
                '\u0015' -> inFieldCode = false
                else -> if (!inFieldCode) stripped.append(ch)
            }
        }

        val normalized = stripped.toString()
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u000B', '\n')

        val html = StringBuilder()
        val plain = StringBuilder()
        val pendingTableRows = ArrayList<List<String>>()
        val currentCells = ArrayList<String>()
        val cellBuf = StringBuilder()

        fun flushTable() {
            if (pendingTableRows.isEmpty()) return
            html.append("<div class=\"tbl-wrap\"><table>\n")
            for (row in pendingTableRows) {
                html.append("<tr>")
                for (c in row) {
                    html.append("<td>").append(escapeHtml(c).ifBlank { "&nbsp;" }).append("</td>")
                }
                html.append("</tr>\n")
            }
            html.append("</table></div>\n")
            pendingTableRows.clear()
        }

        val lines = normalized.split('\n')
        for (rawLine in lines) {
            if ('\u0007' in rawLine) {
                for (ch in rawLine) {
                    if (ch == '\u0007') {
                        currentCells.add(cellBuf.toString().trim())
                        cellBuf.clear()
                    } else if (ch >= ' ' || ch == '\t') {
                        cellBuf.append(ch)
                    }
                }
                if (currentCells.size == 1 && currentCells[0].isEmpty()) {
                    // End-of-row marker in Word tables (empty cell after row cells)
                    currentCells.clear()
                } else if (currentCells.isNotEmpty()) {
                    pendingTableRows.add(currentCells.toList())
                    if (plain.isNotEmpty()) plain.append('\n')
                    plain.append(currentCells.joinToString(" | "))
                    currentCells.clear()
                }
            } else {
                flushTable()
                val clean = rawLine.filter { it >= ' ' || it == '\t' }.trim()
                if (clean.isEmpty()) {
                    html.append("<p>&nbsp;</p>\n")
                } else {
                    if (plain.isNotEmpty()) plain.append('\n')
                    plain.append(clean)
                    val isLikelyHeading = clean.length in 3..70 && !clean.endsWith(".") &&
                        clean.count { it == ' ' } <= 8 && html.length < 400
                    if (isLikelyHeading && html.isEmpty()) {
                        html.append("<h2>").append(escapeHtml(clean)).append("</h2>\n")
                    } else {
                        html.append("<p>").append(escapeHtml(clean)).append("</p>\n")
                    }
                }
            }
        }
        flushTable()

        val plainStr = plain.toString().trim()
        val words = if (plainStr.isBlank()) 0 else plainStr.split(Regex("\\s+")).size
        return RichDocumentData(
            formatLabel = "DOC",
            bodyHtml = html.toString().ifBlank { "<p><em>Empty document</em></p>" },
            plainText = plainStr,
            wordCount = words
        )
    }

    // ═══════════════════════════════════════════════════════════════════════
    // RTF PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private data class RtfState(
        var bold: Boolean = false,
        var italic: Boolean = false,
        var underline: Boolean = false,
        var strike: Boolean = false,
        var fontSizeHalfPt: Int = 24, // 12pt
        var colorIndex: Int = 0,
        var highlightIndex: Int = 0,
        var align: String = "",
        var leftIndentTwips: Int = 0,
        var spaceBeforeTwips: Int = 0,
        var spaceAfterTwips: Int = 0,
        var ucSkip: Int = 1,
        var superSub: String? = null,
        var inTable: Boolean = false,
        var skipGroup: Boolean = false
    ) {
        fun copyState() = copy()
    }

    private fun parseRtf(file: File): RichDocumentData {
        val raw = file.readText(Charsets.ISO_8859_1)
        val cp1252 = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
        var activeCharset = cp1252

        val colorTable = ArrayList<String?>()
        val stack = ArrayDeque<RtfState>()
        var st = RtfState()

        val bodyHtml = StringBuilder(4096)
        val plain = StringBuilder(2048)
        val currentRun = StringBuilder()
        val currentPara = StringBuilder()
        val currentTableRows = ArrayList<List<String>>()
        val currentTableCells = ArrayList<String>()

        var inColorTbl = false
        var colorTblDepth = -1
        var curRed = 0; var curGreen = 0; var curBlue = 0
        var hasColorComponent = false
        var inPict = false
        var pictDepth = -1
        var pictMime = "image/png"
        val pictHex = StringBuilder()
        var totalImgBytes = 0

        fun flushTable() {
            if (currentTableRows.isEmpty()) return
            bodyHtml.append("<div class=\"tbl-wrap\"><table>\n")
            for (row in currentTableRows) {
                bodyHtml.append("<tr>")
                for (c in row) {
                    bodyHtml.append("<td>").append(c.ifBlank { "&nbsp;" }).append("</td>")
                }
                bodyHtml.append("</tr>\n")
            }
            bodyHtml.append("</table></div>\n")
            currentTableRows.clear()
        }

        fun flushRun() {
            if (currentRun.isEmpty()) return
            val txt = currentRun.toString()
            currentRun.clear()
            plain.append(txt)
            val colorHex = colorTable.getOrNull(st.colorIndex)
            val hlHex = colorTable.getOrNull(st.highlightIndex)
            currentPara.append(
                wrapStyledText(
                    text = txt,
                    bold = st.bold,
                    italic = st.italic,
                    underline = st.underline,
                    strike = st.strike,
                    vertAlign = st.superSub,
                    sizePt = (st.fontSizeHalfPt / 2f).takeIf { it != 12f },
                    colorHex = colorHex,
                    highlightBg = hlHex?.let { "#$it" },
                    fontFamily = null
                )
            )
        }

        fun flushParagraph() {
            flushRun()
            if (st.inTable) {
                if (currentPara.isNotEmpty()) currentPara.append("<br/>")
                return
            }
            flushTable()
            val css = ArrayList<String>()
            if (st.align.isNotBlank()) css.add("text-align:${st.align}")
            if (st.leftIndentTwips > 0) css.add("margin-left:${(st.leftIndentTwips / 20f).roundToInt()}pt")
            if (st.spaceBeforeTwips > 0) css.add("margin-top:${(st.spaceBeforeTwips / 20f).roundToInt()}pt")
            if (st.spaceAfterTwips > 0) css.add("margin-bottom:${(st.spaceAfterTwips / 20f).roundToInt()}pt")
            val attr = if (css.isEmpty()) "" else " style=\"${css.joinToString(";")}\""
            val content = currentPara.toString().ifBlank { "&nbsp;" }
            bodyHtml.append("<p$attr>").append(content).append("</p>\n")
            currentPara.clear()
            plain.append('\n')
        }

        val skipDestinations = setOf(
            "fonttbl", "stylesheet", "info", "header", "footer", "headerl", "headerr",
            "headerf", "footerl", "footerr", "footerf", "fldinst", "listtable",
            "listoverridetable", "revtbl", "rsidtbl", "generator", "xmlnstbl", "latentstyles",
            "datastore", "themedata", "colorschememapping", "pgdsctbl", "mmathPr", "object"
        )

        var i = 0
        val len = raw.length
        var starPending = false
        while (i < len) {
            val ch = raw[i]
            when (ch) {
                '{' -> {
                    flushRun()
                    stack.addLast(st.copyState())
                    st = st.copyState()
                    starPending = false
                    i++
                }
                '}' -> {
                    flushRun()
                    if (inPict && stack.size < pictDepth) {
                        inPict = false
                        if (totalImgBytes < MAX_TOTAL_IMAGE_BYTES && pictHex.length >= 16) {
                            val imgBytes = decodeHexBytes(pictHex.toString())
                            if (imgBytes != null && imgBytes.size <= MAX_INLINE_IMAGE_BYTES) {
                                totalImgBytes += imgBytes.size
                                val b64 = Base64.encodeToString(imgBytes, Base64.NO_WRAP)
                                currentPara.append("<img src=\"data:$pictMime;base64,$b64\" alt=\"image\"/>")
                            }
                        }
                        pictHex.clear()
                    }
                    if (inColorTbl && stack.size < colorTblDepth) {
                        inColorTbl = false
                    }
                    st = if (stack.isNotEmpty()) stack.removeLast() else RtfState()
                    starPending = false
                    i++
                }
                '\\' -> {
                    if (i + 1 >= len) break
                    val next = raw[i + 1]
                    when {
                        next == '*' -> {
                            starPending = true
                            i += 2
                        }
                        next == '\\' || next == '{' || next == '}' -> {
                            if (!st.skipGroup && !inColorTbl && !inPict) currentRun.append(next)
                            starPending = false
                            i += 2
                        }
                        next == '~' -> {
                            if (!st.skipGroup && !inColorTbl && !inPict) currentRun.append('\u00A0')
                            i += 2
                        }
                        next == '-' || next == '_' -> {
                            if (!st.skipGroup && !inColorTbl && !inPict && next == '_') currentRun.append('-')
                            i += 2
                        }
                        next == '\r' || next == '\n' -> {
                            flushParagraph()
                            i += 2
                        }
                        next == '\'' -> {
                            if (i + 3 < len) {
                                val hex = raw.substring(i + 2, i + 4).toIntOrNull(16)
                                if (hex != null && !st.skipGroup && !inColorTbl && !inPict) {
                                    currentRun.append(String(byteArrayOf(hex.toByte()), activeCharset))
                                }
                                i += 4
                            } else i += 2
                        }
                        next.isLetter() -> {
                            var j = i + 1
                            while (j < len && raw[j].isLetter()) j++
                            val word = raw.substring(i + 1, j)
                            var k = j
                            if (k < len && (raw[k] == '-' || raw[k].isDigit())) {
                                if (raw[k] == '-') k++
                                while (k < len && raw[k].isDigit()) k++
                            }
                            val param = if (k > j) raw.substring(j, k).toIntOrNull() else null
                            if (k < len && raw[k] == ' ') k++
                            i = k

                            if (starPending && word !in setOf("pict", "shppict", "listtext")) {
                                st.skipGroup = true
                                starPending = false
                                continue
                            }
                            starPending = false

                            when (word) {
                                in skipDestinations -> st.skipGroup = true
                                "colortbl" -> {
                                    inColorTbl = true
                                    colorTblDepth = stack.size
                                    colorTable.clear()
                                    curRed = 0; curGreen = 0; curBlue = 0; hasColorComponent = false
                                }
                                "pict" -> {
                                    inPict = true
                                    pictDepth = stack.size
                                    pictHex.clear()
                                    st.skipGroup = false
                                }
                                "pngblip" -> if (inPict) pictMime = "image/png"
                                "jpegblip" -> if (inPict) pictMime = "image/jpeg"
                                "ansicpg" -> if (param != null) {
                                    runCatching { activeCharset = Charset.forName("windows-$param") }
                                }
                                "red" -> if (inColorTbl && param != null) { curRed = param.coerceIn(0, 255); hasColorComponent = true }
                                "green" -> if (inColorTbl && param != null) { curGreen = param.coerceIn(0, 255); hasColorComponent = true }
                                "blue" -> if (inColorTbl && param != null) { curBlue = param.coerceIn(0, 255); hasColorComponent = true }
                                "b" -> st.bold = param != 0
                                "i" -> st.italic = param != 0
                                "ul" -> st.underline = param != 0
                                "ulnone" -> st.underline = false
                                "strike" -> st.strike = param != 0
                                "super" -> st.superSub = "superscript"
                                "sub" -> st.superSub = "subscript"
                                "nosupersub" -> st.superSub = null
                                "fs" -> if (param != null) st.fontSizeHalfPt = param.coerceIn(12, 144)
                                "cf" -> if (param != null) st.colorIndex = param
                                "highlight", "cb" -> if (param != null) st.highlightIndex = param
                                "ql" -> st.align = "left"
                                "qc" -> st.align = "center"
                                "qr" -> st.align = "right"
                                "qj" -> st.align = "justify"
                                "li" -> if (param != null) st.leftIndentTwips = param.coerceAtLeast(0)
                                "sb" -> if (param != null) st.spaceBeforeTwips = param.coerceAtLeast(0)
                                "sa" -> if (param != null) st.spaceAfterTwips = param.coerceAtLeast(0)
                                "pard" -> {
                                    st.align = ""; st.leftIndentTwips = 0
                                    st.spaceBeforeTwips = 0; st.spaceAfterTwips = 0
                                    st.inTable = false
                                }
                                "plain" -> {
                                    st.bold = false; st.italic = false; st.underline = false
                                    st.strike = false; st.fontSizeHalfPt = 24
                                    st.colorIndex = 0; st.highlightIndex = 0; st.superSub = null
                                }
                                "intbl" -> st.inTable = true
                                "trowd" -> {
                                    currentTableCells.clear()
                                    st.inTable = true
                                }
                                "cell" -> {
                                    flushRun()
                                    currentTableCells.add(currentPara.toString())
                                    currentPara.clear()
                                    plain.append(" | ")
                                }
                                "row" -> {
                                    if (currentTableCells.isNotEmpty()) {
                                        currentTableRows.add(currentTableCells.toList())
                                        currentTableCells.clear()
                                    }
                                    plain.append('\n')
                                }
                                "par", "sect", "page" -> flushParagraph()
                                "line" -> if (!st.skipGroup) { flushRun(); currentPara.append("<br/>"); plain.append('\n') }
                                "tab" -> if (!st.skipGroup) { currentRun.append("    ") }
                                "emdash" -> if (!st.skipGroup) currentRun.append('—')
                                "endash" -> if (!st.skipGroup) currentRun.append('–')
                                "lquote" -> if (!st.skipGroup) currentRun.append('‘')
                                "rquote" -> if (!st.skipGroup) currentRun.append('’')
                                "ldblquote" -> if (!st.skipGroup) currentRun.append('“')
                                "rdblquote" -> if (!st.skipGroup) currentRun.append('”')
                                "bullet" -> if (!st.skipGroup) currentRun.append('•')
                                "uc" -> if (param != null) st.ucSkip = param.coerceIn(0, 8)
                                "u" -> if (param != null) {
                                    val codePoint = if (param < 0) param + 65536 else param
                                    if (!st.skipGroup && !inColorTbl && !inPict) {
                                        currentRun.append(codePoint.toChar())
                                    }
                                    // Skip ANSI fallback characters after \uN
                                    var skipped = 0
                                    while (skipped < st.ucSkip && i < len && raw[i] != '{' && raw[i] != '}') {
                                        if (raw[i] == '\\' && i + 3 < len && raw[i + 1] == '\'') {
                                            i += 4
                                        } else {
                                            i++
                                        }
                                        skipped++
                                    }
                                }
                            }
                        }
                        else -> i += 2
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    when {
                        inColorTbl -> {
                            if (ch == ';') {
                                if (hasColorComponent) {
                                    colorTable.add("%02X%02X%02X".format(Locale.US, curRed, curGreen, curBlue))
                                } else {
                                    colorTable.add(null)
                                }
                                curRed = 0; curGreen = 0; curBlue = 0; hasColorComponent = false
                            }
                        }
                        inPict -> {
                            if (ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F') {
                                if (pictHex.length < MAX_INLINE_IMAGE_BYTES * 2) pictHex.append(ch)
                            }
                        }
                        !st.skipGroup -> currentRun.append(ch)
                    }
                    i++
                }
            }
        }
        flushRun()
        if (currentPara.isNotEmpty()) {
            flushParagraph()
        }
        flushTable()

        val plainStr = plain.toString().trim()
        val words = if (plainStr.isBlank()) 0 else plainStr.split(Regex("\\s+")).size
        return RichDocumentData(
            formatLabel = "RTF",
            bodyHtml = bodyHtml.toString().ifBlank { "<p><em>Empty RTF document</em></p>" },
            plainText = plainStr,
            wordCount = words
        )
    }

    private fun decodeHexBytes(hex: String): ByteArray? {
        val len = hex.length and 0x7FFF_FFFE
        if (len <= 0) return null
        val out = ByteArray(len / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    // ═══════════════════════════════════════════════════════════════════════
    // ODT (OPENDOCUMENT TEXT) PARSER
    // ═══════════════════════════════════════════════════════════════════════

    private data class OdtStyleDef(
        val align: String? = null,
        val fontSizePt: Float? = null,
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val underline: Boolean? = null,
        val strike: Boolean? = null,
        val colorHex: String? = null,
        val bgHex: String? = null,
        val marginLeftPt: Float? = null,
        val marginTopPt: Float? = null,
        val marginBottomPt: Float? = null
    )

    private fun parseOdt(file: File): RichDocumentData {
        ZipFile(file).use { zip ->
            val contentEntry = zip.getEntry("content.xml")
                ?: return RichDocumentData("ODT", "", "", errorMessage = "Missing content.xml in ODT document.")

            val styles = HashMap<String, OdtStyleDef>()
            zip.getEntry("styles.xml")?.let { e ->
                zip.getInputStream(e).use { parseOdtAutomaticStyles(it, styles) }
            }

            val html = StringBuilder(4096)
            val plain = StringBuilder(2048)
            var totalImgBytes = 0

            fun loadOdtImage(href: String): String? {
                if (totalImgBytes >= MAX_TOTAL_IMAGE_BYTES) return null
                if (href.startsWith("http://", true) || href.startsWith("https://", true)) return null
                val clean = href.removePrefix("./").removePrefix("/")
                val entry = zip.getEntry(clean) ?: return null
                if (entry.size > MAX_INLINE_IMAGE_BYTES) return null
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                if (bytes.isEmpty() || bytes.size > MAX_INLINE_IMAGE_BYTES) return null
                totalImgBytes += bytes.size
                val mime = guessImageMime(clean)
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                return "<img src=\"data:$mime;base64,$b64\" alt=\"image\"/>"
            }

            zip.getInputStream(contentEntry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")

                var inBody = false
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> {
                            when (tag) {
                                "style" -> parseOdtStyleTag(parser, styles)
                                "text" -> if (parser.name == "office:text") inBody = true
                                "h" -> if (inBody) {
                                    val lvl = attrAnyNs(parser, "outline-level")?.toIntOrNull()?.coerceIn(1, 6) ?: 2
                                    val styleName = attrAnyNs(parser, "style-name")
                                    val (inner, txt) = parseOdtInlineContainer(parser, "h", styles, ::loadOdtImage)
                                    if (inner.isNotBlank()) {
                                        html.append("<h$lvl").append(odtStyleAttr(styles[styleName])).append(">")
                                            .append(inner).append("</h$lvl>\n")
                                    }
                                    if (txt.isNotBlank()) {
                                        if (plain.isNotEmpty()) plain.append('\n')
                                        plain.append(txt)
                                    }
                                }
                                "p" -> if (inBody) {
                                    val styleName = attrAnyNs(parser, "style-name")
                                    val (inner, txt) = parseOdtInlineContainer(parser, "p", styles, ::loadOdtImage)
                                    html.append("<p").append(odtStyleAttr(styles[styleName])).append(">")
                                        .append(inner.ifBlank { "&nbsp;" }).append("</p>\n")
                                    if (txt.isNotBlank()) {
                                        if (plain.isNotEmpty()) plain.append('\n')
                                        plain.append(txt)
                                    }
                                }
                                "list" -> if (inBody) {
                                    html.append(parseOdtList(parser, styles, ::loadOdtImage, plain))
                                }
                                "table" -> if (inBody) {
                                    html.append(parseOdtTable(parser, styles, ::loadOdtImage, plain))
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name == "office:text") inBody = false
                        }
                    }
                    ev = parser.next()
                }
            }

            val plainStr = plain.toString().trim()
            val words = if (plainStr.isBlank()) 0 else plainStr.split(Regex("\\s+")).size
            return RichDocumentData(
                formatLabel = "ODT",
                bodyHtml = html.toString().ifBlank { "<p><em>Empty ODT document</em></p>" },
                plainText = plainStr,
                wordCount = words
            )
        }
    }

    private fun parseOdtAutomaticStyles(input: InputStream, styles: MutableMap<String, OdtStyleDef>) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && (parser.name?.substringAfter(':') == "style")) {
                parseOdtStyleTag(parser, styles)
            }
            ev = parser.next()
        }
    }

    private fun parseOdtStyleTag(parser: XmlPullParser, styles: MutableMap<String, OdtStyleDef>) {
        val name = attrAnyNs(parser, "name")
        var def = OdtStyleDef()
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (tag) {
                        "paragraph-properties" -> {
                            val align = when (attrAnyNs(parser, "text-align")) {
                                "center" -> "center"
                                "end", "right" -> "right"
                                "justify" -> "justify"
                                "start", "left" -> "left"
                                else -> null
                            }
                            def = def.copy(
                                align = align ?: def.align,
                                marginLeftPt = parseOdtDimensionPt(attrAnyNs(parser, "margin-left")) ?: def.marginLeftPt,
                                marginTopPt = parseOdtDimensionPt(attrAnyNs(parser, "margin-top")) ?: def.marginTopPt,
                                marginBottomPt = parseOdtDimensionPt(attrAnyNs(parser, "margin-bottom")) ?: def.marginBottomPt
                            )
                        }
                        "text-properties" -> {
                            val fs = parseOdtDimensionPt(attrAnyNs(parser, "font-size"))
                            val fw = attrAnyNs(parser, "font-weight")
                            val fstyle = attrAnyNs(parser, "font-style")
                            val ul = attrAnyNs(parser, "text-underline-style")
                            val lt = attrAnyNs(parser, "text-line-through-style")
                            val col = attrAnyNs(parser, "color")?.removePrefix("#")
                            val bg = attrAnyNs(parser, "background-color")?.takeIf { !it.equals("transparent", true) }?.removePrefix("#")
                            def = def.copy(
                                fontSizePt = fs ?: def.fontSizePt,
                                bold = if (fw != null) fw == "bold" || (fw.toIntOrNull() ?: 400) >= 600 else def.bold,
                                italic = if (fstyle != null) fstyle == "italic" || fstyle == "oblique" else def.italic,
                                underline = if (ul != null) ul != "none" else def.underline,
                                strike = if (lt != null) lt != "none" else def.strike,
                                colorHex = col ?: def.colorHex,
                                bgHex = bg ?: def.bgHex
                            )
                        }
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }
        if (!name.isNullOrBlank()) styles[name] = def
    }

    private fun parseOdtInlineContainer(
        parser: XmlPullParser,
        endTag: String,
        styles: Map<String, OdtStyleDef>,
        imageLoader: (String) -> String?
    ): Pair<String, String> {
        val html = StringBuilder()
        val plain = StringBuilder()
        val spanStack = ArrayDeque<OdtStyleDef?>()
        var depth = 1

        fun emitText(txt: String) {
            if (txt.isEmpty()) return
            plain.append(txt)
            val active = spanStack.lastOrNull()
            if (active == null) {
                html.append(escapeHtml(txt))
            } else {
                html.append(
                    wrapStyledText(
                        text = txt,
                        bold = active.bold == true,
                        italic = active.italic == true,
                        underline = active.underline == true,
                        strike = active.strike == true,
                        vertAlign = null,
                        sizePt = active.fontSizePt,
                        colorHex = active.colorHex,
                        highlightBg = active.bgHex?.let { "#$it" },
                        fontFamily = null
                    )
                )
            }
        }

        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (tag) {
                        "span" -> {
                            val st = attrAnyNs(parser, "style-name")?.let { styles[it] }
                            spanStack.addLast(st)
                        }
                        "s" -> {
                            val c = attrAnyNs(parser, "c")?.toIntOrNull()?.coerceIn(1, 20) ?: 1
                            html.append("&nbsp;".repeat(c))
                            plain.append(" ".repeat(c))
                        }
                        "tab" -> {
                            html.append("&nbsp;&nbsp;&nbsp;&nbsp;")
                            plain.append('\t')
                        }
                        "line-break" -> {
                            html.append("<br/>")
                            plain.append('\n')
                        }
                        "image" -> {
                            val href = attrAnyNs(parser, "href")
                            if (href != null) imageLoader(href)?.let { html.append(it) }
                        }
                    }
                }
                XmlPullParser.TEXT -> emitText(parser.text ?: "")
                XmlPullParser.END_TAG -> {
                    if (tag == "span" && spanStack.isNotEmpty()) spanStack.removeLast()
                    if (tag == endTag && depth == 1) depth = 0 else depth--
                }
            }
        }
        return html.toString() to plain.toString()
    }

    private fun parseOdtList(
        parser: XmlPullParser,
        styles: Map<String, OdtStyleDef>,
        imageLoader: (String) -> String?,
        plain: StringBuilder
    ): String {
        val sb = StringBuilder("<ul>\n")
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "list-item" -> {
                            sb.append("<li>")
                            depth++
                        }
                        "p", "h" -> {
                            val (inner, txt) = parseOdtInlineContainer(parser, tag, styles, imageLoader)
                            sb.append(inner)
                            if (txt.isNotBlank()) {
                                if (plain.isNotEmpty()) plain.append('\n')
                                plain.append("• ").append(txt)
                            }
                        }
                        "list" -> sb.append(parseOdtList(parser, styles, imageLoader, plain))
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == "list-item") sb.append("</li>\n")
                    if (tag == "list" && depth == 1) depth = 0 else depth--
                }
            }
        }
        sb.append("</ul>\n")
        return sb.toString()
    }

    private fun parseOdtTable(
        parser: XmlPullParser,
        styles: Map<String, OdtStyleDef>,
        imageLoader: (String) -> String?,
        plain: StringBuilder
    ): String {
        val sb = StringBuilder("<div class=\"tbl-wrap\"><table>\n")
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "table-row" -> { sb.append("<tr>"); depth++ }
                        "table-cell" -> {
                            val cs = attrAnyNs(parser, "number-columns-spanned")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                            val rs = attrAnyNs(parser, "number-rows-spanned")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                            sb.append("<td")
                            if (cs > 1) sb.append(" colspan=\"$cs\"")
                            if (rs > 1) sb.append(" rowspan=\"$rs\"")
                            sb.append(">")
                            depth++
                        }
                        "p", "h" -> {
                            val (inner, txt) = parseOdtInlineContainer(parser, tag, styles, imageLoader)
                            sb.append(inner)
                            if (txt.isNotBlank()) {
                                if (plain.isNotEmpty()) plain.append(' ')
                                plain.append(txt)
                            }
                        }
                        else -> depth++
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "table-cell" -> sb.append("</td>")
                        "table-row" -> sb.append("</tr>\n")
                    }
                    if (tag == "table" && depth == 1) depth = 0 else depth--
                }
            }
        }
        sb.append("</table></div>\n")
        return sb.toString()
    }

    private fun odtStyleAttr(def: OdtStyleDef?): String {
        if (def == null) return ""
        val css = ArrayList<String>()
        if (!def.align.isNullOrBlank()) css.add("text-align:${def.align}")
        if (def.marginLeftPt != null && def.marginLeftPt > 0f) css.add("margin-left:${"%.1f".format(Locale.US, def.marginLeftPt)}pt")
        if (def.marginTopPt != null && def.marginTopPt > 0f) css.add("margin-top:${"%.1f".format(Locale.US, def.marginTopPt)}pt")
        if (def.marginBottomPt != null && def.marginBottomPt > 0f) css.add("margin-bottom:${"%.1f".format(Locale.US, def.marginBottomPt)}pt")
        return if (css.isEmpty()) "" else " style=\"${css.joinToString(";")}\""
    }

    private fun parseOdtDimensionPt(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim().lowercase(Locale.US)
        return when {
            s.endsWith("pt") -> s.removeSuffix("pt").toFloatOrNull()
            s.endsWith("cm") -> s.removeSuffix("cm").toFloatOrNull()?.times(28.3465f)
            s.endsWith("mm") -> s.removeSuffix("mm").toFloatOrNull()?.times(2.83465f)
            s.endsWith("in") -> s.removeSuffix("in").toFloatOrNull()?.times(72f)
            else -> null
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // FALLBACK & SHARED HELPERS
    // ═══════════════════════════════════════════════════════════════════════

    private fun parseZipRichDoc(file: File): RichDocumentData {
        var isOdt = false
        ZipFile(file).use { zip ->
            if (zip.getEntry("word/document.xml") == null && zip.getEntry("content.xml") != null) {
                isOdt = true
            }
        }
        return if (isOdt) parseOdt(file) else parseDocx(file)
    }

    private fun parseMarkupOrPlainDoc(file: File, label: String): RichDocumentData {
        val text = readTextWithBom(file)
        val lower = text.trimStart().lowercase(Locale.US)
        return when {
            lower.contains("mime-version:") && (lower.contains("text/html") || lower.contains("<html")) -> {
                parseMhtmlDoc(text, label)
            }
            lower.contains("<w:worddocument") || (lower.startsWith("<?xml") && lower.contains("<w:body")) -> {
                parseWordMl2003(text, label)
            }
            lower.contains("<html") || lower.contains("<!doctype") || lower.contains("<body") ||
                lower.contains("<table") || (lower.contains("<p") && lower.contains("</p>")) ||
                (lower.contains("<div") && lower.contains("</div>")) -> {
                parseHtmlDoc(text, label)
            }
            else -> parsePlainTextString(text, label)
        }
    }

    private fun parseHtmlDoc(rawHtml: String, label: String): RichDocumentData {
        val bodyMatch = Regex("(?is)<body\\b[^>]*>(.*?)</body>").find(rawHtml)
        val inner = (bodyMatch?.groupValues?.get(1) ?: rawHtml)
            .replace(Regex("(?is)<style\\b[^>]*>.*?</style>"), "")
            .replace(Regex("(?is)<script\\b[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<(iframe|object|embed|head|meta|link)\\b[^>]*>.*?</\\1>"), "")
            .replace(Regex("(?is)<(meta|link)\\b[^>]*/?>"), "")
            .replace(Regex("(?is)\\s+on\\w+\\s*=\\s*(\"[^\"]*\"|'[^']*'|\\S+)"), "")
            .replace(Regex("(?is)javascript:"), "")
            .trim()
        val wrapped = if (inner.contains("<table", ignoreCase = true) && !inner.contains("tbl-wrap")) {
            inner.replace(Regex("(?i)<table\\b"), "<div class=\"tbl-wrap\"><table")
                .replace(Regex("(?i)</table>"), "</table></div>")
        } else {
            inner
        }
        val plain = decodeBasicEntities(
            wrapped
                .replace(Regex("(?i)<(br|p|div|li|h[1-6]|tr)\\b[^>]*>"), "\n")
                .replace(Regex("<[^>]+>"), " ")
        ).lines().joinToString("\n") { it.replace(Regex("[ \\t\\xA0]+"), " ").trim() }.trim()
        val words = if (plain.isBlank()) 0 else plain.split(Regex("\\s+")).size
        return RichDocumentData(
            formatLabel = label,
            bodyHtml = wrapped.ifBlank { "<p><em>Empty document</em></p>" },
            plainText = plain,
            wordCount = words
        )
    }

    private fun parseMhtmlDoc(raw: String, label: String): RichDocumentData {
        val htmlPartIdx = raw.indexOf("<html", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: raw.indexOf("<!doctype", ignoreCase = true)
        if (htmlPartIdx < 0) return parsePlainTextString(raw, label)
        val endHtmlIdx = raw.indexOf("</html>", ignoreCase = true)
        var slice = if (endHtmlIdx > htmlPartIdx) raw.substring(htmlPartIdx, endHtmlIdx + 7) else raw.substring(htmlPartIdx)
        // Decode quoted-printable soft line breaks and =XX escapes common in Word MHTML .doc exports
        if (slice.contains("=3D", ignoreCase = true) || slice.contains("=\r\n") || slice.contains("=\n")) {
            slice = decodeQuotedPrintable(slice)
        }
        return parseHtmlDoc(slice, label)
    }

    private fun decodeQuotedPrintable(input: String): String {
        val noSoftBreaks = input.replace("=\r\n", "").replace("=\n", "")
        val out = java.io.ByteArrayOutputStream(noSoftBreaks.length)
        var i = 0
        while (i < noSoftBreaks.length) {
            val c = noSoftBreaks[i]
            if (c == '=' && i + 2 < noSoftBreaks.length) {
                val hi = Character.digit(noSoftBreaks[i + 1], 16)
                val lo = Character.digit(noSoftBreaks[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            out.write(c.code and 0xFF)
            i++
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun parseWordMl2003(xmlText: String, label: String): RichDocumentData {
        val html = StringBuilder()
        val plain = StringBuilder()
        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(xmlText.reader())
            var inP = false
            val pBuf = StringBuilder()
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        when (tag) {
                            "p" -> { inP = true; pBuf.setLength(0) }
                            "t" -> if (inP) pBuf.append(runCatching { parser.nextText() }.getOrDefault(""))
                            "br" -> if (inP) pBuf.append('\n')
                            "tab" -> if (inP) pBuf.append("    ")
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (tag == "p" && inP) {
                            inP = false
                            val line = pBuf.toString().trim()
                            if (line.isEmpty()) {
                                html.append("<p>&nbsp;</p>\n")
                            } else {
                                html.append("<p>").append(escapeHtml(line)).append("</p>\n")
                                if (plain.isNotEmpty()) plain.append('\n')
                                plain.append(line)
                            }
                        }
                    }
                }
                ev = parser.next()
            }
        }
        val plainStr = plain.toString().trim()
        if (plainStr.isEmpty()) return parsePlainTextString(xmlText, label)
        val words = plainStr.split(Regex("\\s+")).size
        return RichDocumentData(label, html.toString(), plainStr, wordCount = words)
    }

    private fun parsePlainTextString(text: String, label: String): RichDocumentData {
        val html = text.lines().joinToString("\n") { line ->
            if (line.isBlank()) "<p>&nbsp;</p>" else "<p>${escapeHtml(line)}</p>"
        }
        val words = if (text.isBlank()) 0 else text.trim().split(Regex("\\s+")).size
        return RichDocumentData(label, html, text, wordCount = words)
    }

    private fun readTextWithBom(file: File): String {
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

    private fun decodeBasicEntities(input: String): String {
        return input
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'")
            .replace("&apos;", "'", ignoreCase = true)
    }

    private fun looksLikeRtf(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val buf = ByteArray(5)
            val n = input.read(buf)
            n == 5 && String(buf, Charsets.US_ASCII) == "{\\rtf"
        }
    }.getOrDefault(false)

    private fun looksLikeZip(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val buf = ByteArray(4)
            val n = input.read(buf)
            n >= 4 && buf[0] == 0x50.toByte() && buf[1] == 0x4B.toByte() &&
                ((buf[2] == 0x03.toByte() && buf[3] == 0x04.toByte()) ||
                    (buf[2] == 0x05.toByte() && buf[3] == 0x06.toByte()))
        }
    }.getOrDefault(false)

    private fun wrapStyledText(
        text: String,
        bold: Boolean,
        italic: Boolean,
        underline: Boolean,
        strike: Boolean,
        vertAlign: String?,
        sizePt: Float?,
        colorHex: String?,
        highlightBg: String?,
        fontFamily: String?
    ): String {
        val escaped = escapeHtml(text)
        val css = ArrayList<String>()
        if (bold) css.add("font-weight:700")
        if (italic) css.add("font-style:italic")
        val deco = ArrayList<String>(2)
        if (underline) deco.add("underline")
        if (strike) deco.add("line-through")
        if (deco.isNotEmpty()) css.add("text-decoration:${deco.joinToString(" ")}")
        if (sizePt != null) css.add("font-size:${"%.1f".format(Locale.US, sizePt)}pt")
        val cleanColor = normalizeHex6(colorHex)
        var darkSafeAttr = ""
        if (cleanColor != null) {
            css.add("color:#$cleanColor")
            if (isVeryDarkColor(cleanColor)) darkSafeAttr = " data-dark-safe=\"1\""
        }
        if (!highlightBg.isNullOrBlank()) {
            css.add("background-color:$highlightBg;padding:0 2px;border-radius:3px")
            if (highlightBg.startsWith("#")) css.add("color:#111111")
        }
        if (!fontFamily.isNullOrBlank()) css.add("font-family:$fontFamily")

        val inner = when (vertAlign) {
            "superscript" -> "<sup>$escaped</sup>"
            "subscript" -> "<sub>$escaped</sub>"
            else -> escaped
        }
        return if (css.isEmpty()) inner else "<span style=\"${css.joinToString(";")}\"$darkSafeAttr>$inner</span>"
    }

    private fun isVeryDarkColor(hex6: String): Boolean {
        val rgb = hex6.toIntOrNull(16) ?: return false
        val r = (rgb ushr 16) and 0xFF
        val g = (rgb ushr 8) and 0xFF
        val b = rgb and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b) < 55.0
    }

    private fun normalizeHex6(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim().removePrefix("#").uppercase(Locale.US)
        if (clean.length == 6 && clean.all { it in '0'..'9' || it in 'A'..'F' }) return clean
        return null
    }

    private fun mapWordHighlightColor(name: String?): String? {
        return when (name?.lowercase(Locale.US)) {
            "yellow" -> "#FFF176"
            "green" -> "#A5D6A7"
            "cyan" -> "#80DEEA"
            "magenta" -> "#F48FB1"
            "blue" -> "#90CAF9"
            "red" -> "#EF9A9A"
            "lightgray", "lightGray" -> "#E0E0E0"
            "darkgray", "darkGray" -> "#B0BEC5"
            else -> null
        }
    }

    private fun mapCssFont(name: String): String {
        val lower = name.lowercase(Locale.US)
        return when {
            "mono" in lower || "consolas" in lower || "courier" in lower || "menlo" in lower ->
                "ui-monospace, Menlo, Consolas, monospace"
            ("serif" in lower && "sans" !in lower) || "times" in lower || "cambria" in lower || "georgia" in lower || "garamond" in lower ->
                "Georgia, 'Times New Roman', serif"
            else -> "-apple-system, Roboto, 'Noto Sans', sans-serif"
        }
    }

    private fun guessImageMime(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase(Locale.US)) {
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            else -> "image/png"
        }
    }

    private fun escapeHtml(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun attrVal(parser: XmlPullParser, localName: String): String? = attrAnyNs(parser, localName)

    private fun attrAnyNs(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val n = parser.getAttributeName(i)
            if (n == localName || n.endsWith(":$localName")) return parser.getAttributeValue(i)
        }
        return null
    }
}
