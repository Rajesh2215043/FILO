package com.filo.filemanager.archive

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

class UnsupportedArchiveFormatException(message: String) : Exception(message)

object ArchiveHandlerFactory {
    suspend fun create(context: Context, source: Uri): ArchiveHandler = withContext(Dispatchers.IO) {
        val magicBytes = ByteArray(8)
        var bytesRead = 0
        context.contentResolver.openInputStream(source)?.use { input ->
            bytesRead = input.read(magicBytes)
        } ?: throw Exception("Could not read source archive")

        if (bytesRead < 4) {
            throw UnsupportedArchiveFormatException("File is too small to be a valid archive")
        }

        // ZIP magic bytes: PK\x03\x04
        if (magicBytes[0] == 'P'.code.toByte() && magicBytes[1] == 'K'.code.toByte() &&
            magicBytes[2] == 0x03.toByte() && magicBytes[3] == 0x04.toByte()) {
            return@withContext ZipArchiveHandler(context)
        }

        if (bytesRead >= 7) {
            // RAR4 magic bytes: Rar!\x1A\x07\x00
            val isRar4 = magicBytes[0] == 'R'.code.toByte() && magicBytes[1] == 'a'.code.toByte() &&
                    magicBytes[2] == 'r'.code.toByte() && magicBytes[3] == '!'.code.toByte() &&
                    magicBytes[4] == 0x1A.toByte() && magicBytes[5] == 0x07.toByte() && magicBytes[6] == 0x00.toByte()

            if (isRar4) {
                return@withContext RarArchiveHandler(context)
            }
        }

        if (bytesRead >= 8) {
            // RAR5 magic bytes: Rar!\x1A\x07\x01\x00
            val isRar5 = magicBytes[0] == 'R'.code.toByte() && magicBytes[1] == 'a'.code.toByte() &&
                    magicBytes[2] == 'r'.code.toByte() && magicBytes[3] == '!'.code.toByte() &&
                    magicBytes[4] == 0x1A.toByte() && magicBytes[5] == 0x07.toByte() &&
                    magicBytes[6] == 0x01.toByte() && magicBytes[7] == 0x00.toByte()

            if (isRar5) {
                return@withContext RarArchiveHandler(context)
            }
        }

        val lowerName = (source.lastPathSegment ?: source.path ?: "").lowercase()

        // GZIP magic bytes: 1F 8B (.tar.gz / .tgz / .gz)
        if (bytesRead >= 2 && magicBytes[0] == 0x1F.toByte() && magicBytes[1] == 0x8B.toByte()) {
            val isTarGz = lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz")
            return@withContext TarArchiveHandler(context, isGzipped = true, isStandaloneGzip = !isTarGz)
        }

        // Plain TAR archive (check extension or "ustar" signature at offset 257)
        val isTar = lowerName.endsWith(".tar") || run {
            try {
                context.contentResolver.openInputStream(source)?.use { input ->
                    var skipped = 0L
                    while (skipped < 257L) {
                        val s = input.skip(257L - skipped)
                        if (s <= 0) break
                        skipped += s
                    }
                    val sig = ByteArray(5)
                    val read = if (skipped == 257L) input.read(sig) else 0
                    read == 5 && String(sig, Charsets.US_ASCII) == "ustar"
                } ?: false
            } catch (_: Exception) {
                false
            }
        }
        if (isTar) {
            return@withContext TarArchiveHandler(context, isGzipped = false, isStandaloneGzip = false)
        }

        throw UnsupportedArchiveFormatException("Unsupported archive format. Supported: ZIP, RAR, TAR, TAR.GZ, TGZ, and GZ.")
    }
}
