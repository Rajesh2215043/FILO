package com.filo.filemanager

import org.junit.Assert.assertEquals
import org.junit.Test

class InstalledAppBackupNamingTest {
    @Test
    fun backupPreservesChineseAppName() {
        assertEquals("文件管理器_v1.2.3.apk", sanitizeBackupFileName("文件管理器", "1.2.3", "apk"))
        assertEquals("我的 应用_v2.0.apks", sanitizeBackupFileName("我的 应用", "2.0", "apks"))
    }

    @Test
    fun backupStillRejectsPathSeparators() {
        assertEquals("文_件_管理_v2.apk", sanitizeBackupFileName("文/件\\管理", "2", "apk"))
    }

    @Test
    fun backupPreservesExistingAsciiBehavior() {
        assertEquals("FILO_v3.6.1.apk", sanitizeBackupFileName("FILO", "3.6.1", "apk"))
        assertEquals("app_v1.0.apk", sanitizeBackupFileName(" ", "", "apk"))
    }
}
