package com.filo.filemanager.ui.office

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RichDocumentParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseRtf_extractsFormattingEscapesHtmlAndAppliesDarkLightThemes() {
        val file = tempFolder.newFile("memo.rtf")
        file.writeText(
            """
            {\rtf1\ansi\deff0
            {\b Quarterly Review} <script>alert(1)</script>\par
            {\i Prepared offline} — Total: 42\par
            }
            """.trimIndent(),
            Charsets.UTF_8
        )

        val doc = RichDocumentParser.parse(file)
        assertNull(doc.errorMessage)
        assertTrue(doc.formatLabel.contains("RTF"))
        assertTrue(doc.plainText.contains("Quarterly Review"))
        assertTrue(doc.plainText.contains("Prepared offline"))
        assertFalse(doc.bodyHtml.contains("<script>"))
        assertTrue(doc.bodyHtml.contains("&lt;script&gt;"))

        val darkHtml = doc.buildThemedHtml(isDark = true, textZoomPercent = 120)
        val lightHtml = doc.buildThemedHtml(isDark = false, textZoomPercent = 100)
        assertTrue(darkHtml.contains("color-scheme: dark"))
        assertTrue(lightHtml.contains("color-scheme: light"))
        assertFalse(darkHtml.contains("http://"))
        assertFalse(darkHtml.contains("https://"))
    }

    @Test
    fun parseDoc_readsHwpfPieceTableCompressedAndUnicodePieces() {
        val file = tempFolder.newFile("contract.doc")
        val part1 = "Agreement Title\r"
        val part2 = "Clause 1 — Offline Signed\r"
        val part1Bytes = part1.toByteArray(Charsets.ISO_8859_1)
        val part2Bytes = part2.toByteArray(Charsets.UTF_16LE)

        val fc1 = 0x400
        val fc2 = fc1 + part1Bytes.size
        val wordStream = ByteArray(fc2 + part2Bytes.size + 32)
        System.arraycopy(part1Bytes, 0, wordStream, fc1, part1Bytes.size)
        System.arraycopy(part2Bytes, 0, wordStream, fc2, part2Bytes.size)

        // Build Clx in 1Table: 0x02 + lcb (4 + 2*4 + 2*8 = 28) + 3 CPs + 2 PCDs
        val clxLen = 1 + 4 + 28
        val tableStream = ByteArray(clxLen)
        val tbb = ByteBuffer.wrap(tableStream).order(ByteOrder.LITTLE_ENDIAN)
        tbb.put(0, 0x02.toByte())
        tbb.putInt(1, 28)
        tbb.putInt(5, 0)
        tbb.putInt(9, part1.length)
        tbb.putInt(13, part1.length + part2.length)
        // PCD 0 (compressed CP1252 -> fc = (fc1 shl 1) or 0x40000000)
        tbb.putInt(17 + 2, (fc1 shl 1) or 0x40000000)
        // PCD 1 (UTF-16LE -> fc = fc2)
        tbb.putInt(25 + 2, fc2)

        val wbb = ByteBuffer.wrap(wordStream).order(ByteOrder.LITTLE_ENDIAN)
        wbb.putShort(2, 193.toShort())            // nFib >= 193 (Word 97+)
        wbb.putShort(10, 0x0200.toShort())        // use 1Table, unencrypted
        wbb.putInt(0x4C, part1.length + part2.length) // ccpText
        wbb.putInt(0x1A2, 0)                      // fcClx
        wbb.putInt(0x1A6, clxLen)                 // lcbClx

        Ole2TestBuilder.writeCompoundFile(
            file,
            listOf("WordDocument" to wordStream, "1Table" to tableStream)
        )

        val doc = RichDocumentParser.parse(file)
        assertNull(doc.errorMessage)
        assertTrue(doc.plainText.contains("Agreement Title"))
        assertTrue(doc.plainText.contains("Clause 1"))
        assertTrue(doc.plainText.contains("Offline Signed"))
    }

    @Test
    fun parseDoc_readsDisguisedHtmlAndMhtmlDocsSafely() {
        val htmlDoc = tempFolder.newFile("disguised.doc")
        htmlDoc.writeText(
            """
            <!DOCTYPE html>
            <html><body><h1>Project Brief</h1><p>Status: Ready &amp; Verified</p><script>bad()</script></body></html>
            """.trimIndent(),
            Charsets.UTF_8
        )
        val parsedHtml = RichDocumentParser.parse(htmlDoc)
        assertNull(parsedHtml.errorMessage)
        assertTrue(parsedHtml.plainText.contains("Project Brief"))
        assertTrue(parsedHtml.plainText.contains("Status: Ready & Verified"))
        assertFalse(parsedHtml.bodyHtml.contains("<script"))

        val mhtmlDoc = tempFolder.newFile("export.doc")
        mhtmlDoc.writeText(
            """
            MIME-Version: 1.0
            Content-Type: multipart/related; boundary="B123"

            --B123
            Content-Type: text/html; charset="utf-8"
            Content-Transfer-Encoding: quoted-printable

            <html><body><p>Line=3D1 &amp; Line=
            2</p></body></html>
            --B123--
            """.trimIndent(),
            Charsets.UTF_8
        )
        val parsedMhtml = RichDocumentParser.parse(mhtmlDoc)
        assertNull(parsedMhtml.errorMessage)
        assertTrue(parsedMhtml.plainText.contains("Line=1 & Line2"))
    }
}
