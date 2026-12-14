package com.filo.filemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class DocsSortAndGroupTest {

    private fun doc(
        id: Int,
        name: String,
        path: String = "/storage/emulated/0/Download/$name",
        sizeBytes: Long = 1024L,
        lastModified: Long = 1_700_000_000_000L
    ): FileItem = FileItem(
        id = id,
        path = path,
        name = name,
        type = "doc",
        kind = "doc",
        size = "${sizeBytes} B",
        changed = "Today",
        owner = "Me",
        sizeBytes = sizeBytes,
        lastModified = lastModified
    )

    @Test
    fun classifyDocumentCategory_mapsExpectedBuckets() {
        assertEquals("PDF", classifyDocumentCategory("invoice.pdf"))
        assertEquals("Word", classifyDocumentCategory("contract.docx"))
        assertEquals("Word", classifyDocumentCategory("memo.doc"))
        assertEquals("Word", classifyDocumentCategory("notes.rtf"))
        assertEquals("Word", classifyDocumentCategory("draft.odt"))
        assertEquals("Excel & CSV", classifyDocumentCategory("budget.xlsx"))
        assertEquals("Excel & CSV", classifyDocumentCategory("legacy.xls"))
        assertEquals("Excel & CSV", classifyDocumentCategory("export.csv"))
        assertEquals("Excel & CSV", classifyDocumentCategory("export.tsv"))
        assertEquals("PowerPoint", classifyDocumentCategory("slides.pptx"))
        assertEquals("PowerPoint", classifyDocumentCategory("deck.ppt"))
        assertEquals("Text & Others", classifyDocumentCategory("readme.txt"))
        assertEquals("Text & Others", classifyDocumentCategory("config.json"))
    }

    @Test
    fun sortDocumentItems_supportsAllEightModes() {
        val a = doc(1, "alpha.txt", sizeBytes = 300, lastModified = 1000)
        val b = doc(2, "Beta.pdf", sizeBytes = 100, lastModified = 3000)
        val c = doc(3, "gamma.csv", sizeBytes = 200, lastModified = 2000)
        val items = listOf(a, b, c)

        assertEquals(listOf(b, c, a), sortDocumentItems(items, DocsSortBy.DATE_DESC))
        assertEquals(listOf(a, c, b), sortDocumentItems(items, DocsSortBy.DATE_ASC))
        assertEquals(listOf(a, b, c), sortDocumentItems(items, DocsSortBy.NAME_ASC))
        assertEquals(listOf(c, b, a), sortDocumentItems(items, DocsSortBy.NAME_DESC))
        assertEquals(listOf(a, c, b), sortDocumentItems(items, DocsSortBy.SIZE_DESC))
        assertEquals(listOf(b, c, a), sortDocumentItems(items, DocsSortBy.SIZE_ASC))
        assertEquals(listOf(c, b, a), sortDocumentItems(items, DocsSortBy.TYPE_ASC)) // csv, pdf, txt
        assertEquals(listOf(a, b, c), sortDocumentItems(items, DocsSortBy.TYPE_DESC)) // txt, pdf, csv
    }

    @Test
    fun groupDocumentItems_groupsByCategoryDateFolderAndNone() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.OCTOBER)
            set(Calendar.DAY_OF_MONTH, 20)
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        val yesterdayMs = nowMs - 86_400_000L
        val fiveDaysAgoMs = nowMs - 5L * 86_400_000L
        val earlierMonthMs = nowMs - 15L * 86_400_000L
        val olderMs = nowMs - 60L * 86_400_000L

        val fToday = doc(1, "report.pdf", path = "/sdcard/Download/report.pdf", lastModified = nowMs)
        val fYesterday = doc(2, "notes.docx", path = "/sdcard/WhatsApp/notes.docx", lastModified = yesterdayMs)
        val fWeek = doc(3, "table.csv", path = "/sdcard/Download/table.csv", lastModified = fiveDaysAgoMs)
        val fMonth = doc(4, "slides.pptx", path = "/sdcard/Telegram/slides.pptx", lastModified = earlierMonthMs)
        val fOlder = doc(5, "old.txt", path = "/sdcard/Download/old.txt", lastModified = olderMs)
        val all = listOf(fToday, fYesterday, fWeek, fMonth, fOlder)

        val flat = groupDocumentItems(all, DocsGroupBy.NONE, DocsSortBy.NAME_ASC, nowMs)
        assertEquals(1, flat.size)
        assertTrue(flat.containsKey(""))
        assertEquals(5, flat[""]?.size)

        val byCat = groupDocumentItems(all, DocsGroupBy.CATEGORY, DocsSortBy.NAME_ASC, nowMs)
        assertEquals(listOf("PDF", "Word", "Excel & CSV", "PowerPoint", "Text & Others"), byCat.keys.toList())

        val byDate = groupDocumentItems(all, DocsGroupBy.DATE, DocsSortBy.DATE_DESC, nowMs)
        assertTrue(byDate.containsKey("Today"))
        assertTrue(byDate.containsKey("Yesterday"))
        assertTrue(byDate.containsKey("This Week"))
        assertTrue(byDate.containsKey("Earlier This Month"))
        assertEquals(5, byDate.values.sumOf { it.size })

        val byFolder = groupDocumentItems(all, DocsGroupBy.FOLDER, DocsSortBy.NAME_ASC, nowMs)
        assertEquals("Download", byFolder.keys.first())
        assertEquals(3, byFolder["Download"]?.size)
        assertEquals(1, byFolder["WhatsApp"]?.size)
        assertEquals(1, byFolder["Telegram"]?.size)
    }

    @Test
    fun groupCategoryItems_usesDayHeadersForMediaAndSupportsAllCategoryKeys() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.OCTOBER)
            set(Calendar.DAY_OF_MONTH, 20)
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayMs = cal.timeInMillis
        val yesterdayMs = todayMs - 86_400_000L
        val oct15Ms = todayMs - 5L * 86_400_000L

        val img1 = doc(1, "photo1.jpg", path = "/sdcard/DCIM/Camera/photo1.jpg", lastModified = todayMs)
        val img2 = doc(2, "photo2.png", path = "/sdcard/Pictures/photo2.png", lastModified = yesterdayMs)
        val img3 = doc(3, "photo3.jpeg", path = "/sdcard/DCIM/Camera/photo3.jpeg", lastModified = oct15Ms)

        val byDate = groupCategoryItems(
            items = listOf(img1, img2, img3),
            categoryKey = "images",
            groupBy = DocsGroupBy.DATE,
            sortBy = DocsSortBy.DATE_DESC,
            nowMs = todayMs
        )
        assertEquals(listOf("Today", "Yesterday", "Oct 15, 2026"), byDate.keys.toList())

        val byFormat = groupCategoryItems(
            items = listOf(img1, img2, img3),
            categoryKey = "images",
            groupBy = DocsGroupBy.CATEGORY,
            sortBy = DocsSortBy.NAME_ASC,
            nowMs = todayMs
        )
        assertEquals(2, byFormat["JPG"]?.size)
        assertEquals(1, byFormat["PNG"]?.size)

        assertEquals("images", canonicalCategoryKey("Image"))
        assertEquals("apks", canonicalCategoryKey("Apps"))
        assertEquals("Documents", classifyItemByCategoryAndType("downloads", "deck.odp"))
        assertEquals("Documents", classifyItemByCategoryAndType("downloads", "sheet.ods"))
        assertEquals("Audio", classifyItemByCategoryAndType("downloads", "song.mp3"))
        assertEquals("PowerPoint", classifyDocumentCategory("show.ppsx"))
        assertEquals("Excel & CSV", classifyDocumentCategory("budget.ods"))
    }
}
