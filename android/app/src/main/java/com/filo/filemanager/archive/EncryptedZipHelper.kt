package com.filo.filemanager.archive

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.File

/**
 * Creates standard or AES-256 password-protected ZIP archives using already-bundled zip4j.
 */
object EncryptedZipHelper {

    suspend fun createZip(
        sources: List<File>,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(sources.isNotEmpty()) { "Select at least one file or folder." }
            if (outputFile.exists()) outputFile.delete()
            outputFile.parentFile?.mkdirs()

            val params = ZipParameters().apply {
                compressionMethod = CompressionMethod.DEFLATE
                compressionLevel = CompressionLevel.NORMAL
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }

            val zip = if (!password.isNullOrEmpty()) {
                ZipFile(outputFile, password.toCharArray())
            } else {
                ZipFile(outputFile)
            }

            for (src in sources) {
                if (!src.exists()) continue
                if (src.isDirectory) {
                    zip.addFolder(src, params)
                } else {
                    zip.addFile(src, params)
                }
            }
            outputFile
        }
    }
}
