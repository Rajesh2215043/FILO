package com.filo.filemanager

import com.filo.filemanager.archive.EncryptedZipHelper
import com.filo.filemanager.ui.PdfToolsHelper
import com.filo.filemanager.ui.expressive.SmartSearchFilter
import com.filo.filemanager.ui.expressive.SmartSearchHelper
import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class NewFeaturesTest {

    @Test
    fun parsePageRanges_handlesSinglesRangesDuplicatesAndBounds() {
        assertEquals(listOf(0, 1, 2, 4, 6, 7), PdfToolsHelper.parsePageRanges("1-3, 5, 7-8", 10))
        assertEquals(listOf(1, 2, 3), PdfToolsHelper.parsePageRanges("4-2, 2, 3", 10))
        assertEquals(listOf(4), PdfToolsHelper.parsePageRanges("0, 10-12, abc", 5))
        assertEquals(emptyList<Int>(), PdfToolsHelper.parsePageRanges("1-3", 0))
        assertEquals(emptyList<Int>(), PdfToolsHelper.parsePageRanges("   ,  ", 5))
    }

    @Test
    fun smartSearchFilterItems_filtersBySizeAgeAndExtensionGroup() {
        val now = 1_700_000_000_000L
        val dayMs = 86_400_000L
        val items = listOf(
            FileItem(1, "/a/report.pdf", "report.pdf", "pdf", "PDF", "5 MB", "", "Local", sizeBytes = 5_000_000L, lastModified = now - dayMs),
            FileItem(2, "/a/photo.jpg", "photo.jpg", "image", "Image", "200 KB", "", "Local", sizeBytes = 200_000L, lastModified = now - 10 * dayMs),
            FileItem(3, "/a/notes.txt", "notes.txt", "txt", "Text", "10 KB", "", "Local", sizeBytes = 10_000L, lastModified = now - 2 * dayMs),
            FileItem(4, "/a/sub", "sub", "folder", "Folder", "", "", "Local", sizeBytes = 0L, lastModified = now)
        )

        // Inactive returns all items unchanged
        assertEquals(4, SmartSearchHelper.filterItems(items, SmartSearchFilter(), now).size)

        // Size filter excludes small files and folders
        val large = SmartSearchHelper.filterItems(items, SmartSearchFilter(minSizeBytes = 1_000_000L), now)
        assertEquals(listOf("report.pdf"), large.map { it.name })

        // Age filter keeps only items modified within the last 3 days
        val recent = SmartSearchHelper.filterItems(items, SmartSearchFilter(maxAgeDays = 3), now)
        assertEquals(listOf("report.pdf", "notes.txt", "sub"), recent.map { it.name })

        // Extension group filter matches docs and excludes folders
        val docs = SmartSearchHelper.filterItems(items, SmartSearchFilter(extensionGroup = "doc"), now)
        assertEquals(listOf("report.pdf", "notes.txt"), docs.map { it.name })

        // Combined filter
        val recentImages = SmartSearchHelper.filterItems(
            items,
            SmartSearchFilter(extensionGroup = "image", maxAgeDays = 5),
            now
        )
        assertTrue(recentImages.isEmpty())
    }

    @Test
    fun encryptedZipHelper_createsAes256EncryptedZipAndRejectsWrongPassword() = runBlocking {
        val tempDir = Files.createTempDirectory("filo-enczip-test").toFile()
        try {
            val sourceFile = File(tempDir, "secret.txt").apply {
                writeText("Offline encrypted payload")
            }
            val zipOutput = File(tempDir, "protected.zip")
            val extractGood = File(tempDir, "extract_good")
            val extractBad = File(tempDir, "extract_bad")

            val result = EncryptedZipHelper.createZip(
                sources = listOf(sourceFile),
                outputFile = zipOutput,
                password = "CorrectHorseBatteryStaple!"
            )
            assertTrue(result.isSuccess)
            assertTrue(zipOutput.exists())
            assertTrue(ZipFile(zipOutput).isEncrypted)

            // Wrong password fails
            var wrongPasswordFailed = false
            try {
                ZipFile(zipOutput, "WrongPassword".toCharArray()).extractAll(extractBad.absolutePath)
            } catch (_: ZipException) {
                wrongPasswordFailed = true
            }
            assertTrue(wrongPasswordFailed)
            assertFalse(File(extractBad, "secret.txt").exists() && File(extractBad, "secret.txt").readText() == "Offline encrypted payload")

            // Correct password extracts exact content
            ZipFile(zipOutput, "CorrectHorseBatteryStaple!".toCharArray()).extractAll(extractGood.absolutePath)
            assertEquals("Offline encrypted payload", File(extractGood, "secret.txt").readText())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
