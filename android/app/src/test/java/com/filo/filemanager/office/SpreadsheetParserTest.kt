package com.filo.filemanager.ui.office

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SpreadsheetParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseCsv_handlesRfc4180QuotesNewlinesCommasAndUtf8Bom() {
        val file = tempFolder.newFile("sample.csv")
        val csvContent = "Name,Notes,Amount\r\n" +
            "\"Doe, Jane\",\"Line 1\nLine \"\"2\"\"\",42.50\r\n" +
            "Simple,Plain,100\r\n"
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        out.write(csvContent.toByteArray(Charsets.UTF_8))
        file.writeBytes(out.toByteArray())

        val workbook = SpreadsheetParser.parse(file)
        assertNull(workbook.errorMessage)
        assertEquals(1, workbook.sheets.size)
        val sheet = workbook.sheets.first()
        assertEquals(3, sheet.rowCount)
        assertEquals(3, sheet.colCount)
        assertEquals("Name", sheet.getCell(0, 0)?.value)
        assertEquals("Doe, Jane", sheet.getCell(1, 0)?.value)
        assertEquals("Line 1\nLine \"2\"", sheet.getCell(1, 1)?.value)
        assertEquals("42.50", sheet.getCell(1, 2)?.value)
        assertTrue(sheet.getCell(1, 2)?.isNumeric == true)
        assertEquals("Simple", sheet.getCell(2, 0)?.value)
        assertEquals("100", sheet.getCell(2, 2)?.value)
    }

    @Test
    fun parseTsv_handlesUtf16LeBomAndQuotedTabs() {
        val file = tempFolder.newFile("metrics.tsv")
        val tsvContent = "Key\tDescription\tValue\n\"k\t1\"\tAlpha\t7\n"
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        out.write(tsvContent.toByteArray(Charsets.UTF_16LE))
        file.writeBytes(out.toByteArray())

        val workbook = SpreadsheetParser.parse(file)
        assertNull(workbook.errorMessage)
        val sheet = workbook.sheets.first()
        assertEquals(2, sheet.rowCount)
        assertEquals(3, sheet.colCount)
        assertEquals("Key", sheet.getCell(0, 0)?.value)
        assertEquals("k\t1", sheet.getCell(1, 0)?.value)
        assertEquals("Alpha", sheet.getCell(1, 1)?.value)
        assertEquals("7", sheet.getCell(1, 2)?.value)
    }

    @Test
    fun parseXls_readsBiff8WorkbookWithSstLabelsNumbersAndRk() {
        val file = tempFolder.newFile("report_biff8.xls")
        val globals = ByteArrayOutputStream()
        fun writeRecord(out: ByteArrayOutputStream, opcode: Int, payload: ByteArray) {
            val hdr = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            hdr.putShort(opcode.toShort())
            hdr.putShort(payload.size.toShort())
            out.write(hdr.array())
            out.write(payload)
        }

        // Globals BOF (0x0809): BIFF8 version 0x0600, type globals 0x0005
        writeRecord(globals, 0x0809, ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0x0600.toShort())
            putShort(2, 0x0005.toShort())
        }.array())

        // Placeholder BOUNDSHEET (0x0085) — we patch bofOffset once Globals size is known
        val globalsPrefixLen = globals.size()
        val sheetNameBytes = "Summary".toByteArray(Charsets.ISO_8859_1)
        val boundSheetPayload = ByteArray(8 + sheetNameBytes.size)
        val bsBb = ByteBuffer.wrap(boundSheetPayload).order(ByteOrder.LITTLE_ENDIAN)
        bsBb.put(6, sheetNameBytes.size.toByte())
        bsBb.put(7, 0.toByte()) // compressed ASCII
        System.arraycopy(sheetNameBytes, 0, boundSheetPayload, 8, sheetNameBytes.size)
        writeRecord(globals, 0x0085, boundSheetPayload)

        // SST (0x00FC) with 2 shared strings: "Item", "Revenue"
        val sstPayload = ByteArrayOutputStream()
        val sstHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        sstHdr.putInt(2) // total strings
        sstHdr.putInt(2) // unique strings
        sstPayload.write(sstHdr.array())
        for (s in listOf("Item", "Revenue")) {
            val b = s.toByteArray(Charsets.ISO_8859_1)
            val sHdr = ByteBuffer.allocate(3).order(ByteOrder.LITTLE_ENDIAN)
            sHdr.putShort(b.size.toShort())
            sHdr.put(0.toByte())
            sstPayload.write(sHdr.array())
            sstPayload.write(b)
        }
        writeRecord(globals, 0x00FC, sstPayload.toByteArray())
        writeRecord(globals, 0x000A, ByteArray(0)) // EOF globals

        val globalsBytes = globals.toByteArray()
        val sheetOffset = globalsBytes.size
        // Patch bofOffset inside BOUNDSHEET payload (record header = 4 bytes)
        ByteBuffer.wrap(globalsBytes, globalsPrefixLen + 4, 4).slice().order(ByteOrder.LITTLE_ENDIAN).putInt(0, sheetOffset)

        val sheet = ByteArrayOutputStream()
        writeRecord(sheet, 0x0809, ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0x0600.toShort())
            putShort(2, 0x0010.toShort()) // worksheet
        }.array())
        // Row 0, Col 0 -> SST[0] ("Item") via LABELSST (0x00FD)
        writeRecord(sheet, 0x00FD, ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0.toShort())
            putShort(2, 0.toShort())
            putInt(6, 0)
        }.array())
        // Row 0, Col 1 -> SST[1] ("Revenue")
        writeRecord(sheet, 0x00FD, ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0.toShort())
            putShort(2, 1.toShort())
            putInt(6, 1)
        }.array())
        // Row 1, Col 1 -> NUMBER (0x0203) 1234.5
        writeRecord(sheet, 0x0203, ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 1.toShort())
            putShort(2, 1.toShort())
            putDouble(6, 1234.5)
        }.array())
        // Row 2, Col 1 -> RK (0x027E) integer 42 ((42 shl 2) or 0x02)
        writeRecord(sheet, 0x027E, ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 2.toShort())
            putShort(2, 1.toShort())
            putInt(6, (42 shl 2) or 0x02)
        }.array())
        writeRecord(sheet, 0x000A, ByteArray(0)) // EOF worksheet

        val wbStream = ByteArrayOutputStream().apply {
            write(globalsBytes)
            write(sheet.toByteArray())
        }.toByteArray()

        Ole2TestBuilder.writeCompoundFile(file, listOf("Workbook" to wbStream))

        val workbook = SpreadsheetParser.parse(file)
        assertNull(workbook.errorMessage)
        assertEquals(1, workbook.sheets.size)
        val parsed = workbook.sheets.first()
        assertEquals("Summary", parsed.name)
        assertEquals("Item", parsed.getCell(0, 0)?.value)
        assertEquals("Revenue", parsed.getCell(0, 1)?.value)
        assertEquals("1234.5", parsed.getCell(1, 1)?.value)
        assertTrue(parsed.getCell(1, 1)?.isNumeric == true)
        assertEquals("42", parsed.getCell(2, 1)?.value)
    }

    @Test
    fun parseXls_readsBiff5BookStream() {
        val file = tempFolder.newFile("legacy_95.xls")
        val globals = ByteArrayOutputStream()
        fun writeRecord(out: ByteArrayOutputStream, opcode: Int, payload: ByteArray) {
            val hdr = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            hdr.putShort(opcode.toShort())
            hdr.putShort(payload.size.toShort())
            out.write(hdr.array())
            out.write(payload)
        }

        // Globals BOF version 0x0500 (BIFF5)
        writeRecord(globals, 0x0809, ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0x0500.toShort())
            putShort(2, 0x0005.toShort())
        }.array())
        val bsStart = globals.size()
        val sheetName = "Ledger".toByteArray(Charsets.ISO_8859_1)
        val bsPayload = ByteArray(7 + sheetName.size).apply {
            this[6] = sheetName.size.toByte()
            System.arraycopy(sheetName, 0, this, 7, sheetName.size)
        }
        writeRecord(globals, 0x0085, bsPayload)
        writeRecord(globals, 0x000A, ByteArray(0))

        val globalsBytes = globals.toByteArray()
        ByteBuffer.wrap(globalsBytes, bsStart + 4, 4).slice().order(ByteOrder.LITTLE_ENDIAN).putInt(0, globalsBytes.size)

        val sheet = ByteArrayOutputStream()
        writeRecord(sheet, 0x0809, ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0x0500.toShort())
            putShort(2, 0x0010.toShort())
        }.array())
        val labelStr = "Total".toByteArray(Charsets.ISO_8859_1)
        val labelPayload = ByteArray(8 + labelStr.size)
        ByteBuffer.wrap(labelPayload).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0.toShort())
            putShort(2, 0.toShort())
            putShort(6, labelStr.size.toShort())
        }
        System.arraycopy(labelStr, 0, labelPayload, 8, labelStr.size)
        writeRecord(sheet, 0x0204, labelPayload) // LABEL
        writeRecord(sheet, 0x000A, ByteArray(0))

        val bookStream = ByteArrayOutputStream().apply {
            write(globalsBytes)
            write(sheet.toByteArray())
        }.toByteArray()

        Ole2TestBuilder.writeCompoundFile(file, listOf("Book" to bookStream))

        val workbook = SpreadsheetParser.parse(file)
        assertNull(workbook.errorMessage)
        assertEquals(1, workbook.sheets.size)
        assertEquals("Ledger", workbook.sheets.first().name)
        assertEquals("Total", workbook.sheets.first().getCell(0, 0)?.value)
    }

    @Test
    fun parseXls_readsDisguisedHtmlTableExportWithEntitiesAndMergedHeader() {
        val file = tempFolder.newFile("bank_statement.xls")
        file.writeText(
            """
            <html><body>
            <table>
              <tr><th colspan="2">Account &amp; Balance</th></tr>
              <tr><td>Checking&nbsp;1</td><td>1250.75</td></tr>
            </table>
            </body></html>
            """.trimIndent(),
            Charsets.UTF_8
        )

        val workbook = SpreadsheetParser.parse(file)
        assertNull(workbook.errorMessage)
        assertEquals(1, workbook.sheets.size)
        val sheet = workbook.sheets.first()
        assertEquals("Account & Balance", sheet.getCell(0, 0)?.value)
        assertTrue(sheet.getCell(0, 0)?.isBold == true)
        assertEquals("Checking 1", sheet.getCell(1, 0)?.value)
        assertEquals("1250.75", sheet.getCell(1, 1)?.value)
        assertTrue(sheet.getCell(1, 1)?.isNumeric == true)
        assertEquals(1, sheet.mergedRegions.size)
    }
}
