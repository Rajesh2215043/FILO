package com.filo.filemanager.archive

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Pure-Kotlin reader/extractor for .tar, .tar.gz, .tgz, and standalone .gz archives
 * with zero external dependencies and path-traversal protection.
 */
class TarArchiveHandler(
    private val context: Context,
    private val isGzipped: Boolean,
    private val isStandaloneGzip: Boolean = false
) : ArchiveHandler {

    private fun openStream(source: Uri): InputStream {
        val raw = if (source.scheme == "file" || source.scheme == null) {
            FileInputStream(File(source.path ?: source.toString()))
        } else {
            context.contentResolver.openInputStream(source)
                ?: throw IllegalStateException("Could not open archive stream")
        }
        val buffered = BufferedInputStream(raw, 64 * 1024)
        return if (isGzipped) GZIPInputStream(buffered, 64 * 1024) else buffered
    }

    override suspend fun listEntries(source: Uri): List<ArchiveEntryInfo> = withContext(Dispatchers.IO) {
        if (isStandaloneGzip) {
            val baseName = (source.lastPathSegment ?: "file.gz")
                .substringAfterLast('/')
                .removeSuffix(".gz")
                .ifBlank { "extracted_file" }
            return@withContext listOf(ArchiveEntryInfo(baseName, 0L, isDirectory = false, isEncrypted = false))
        }
        val entries = ArrayList<ArchiveEntryInfo>()
        openStream(source).use { stream ->
            val header = ByteArray(512)
            while (readFully(stream, header) == 512) {
                if (header.all { it == 0.toByte() }) break
                val name = parseTarString(header, 0, 100)
                val prefix = parseTarString(header, 345, 155)
                val fullName = if (prefix.isNotEmpty()) "$prefix/$name" else name
                val size = parseOctal(header, 124, 12)
                val typeFlag = header[156].toInt().toChar()
                val isDir = typeFlag == '5' || fullName.endsWith("/")
                if (fullName.isNotBlank() && typeFlag != 'x' && typeFlag != 'g') {
                    entries.add(ArchiveEntryInfo(fullName, size, isDir, isEncrypted = false))
                }
                val pad = ((512 - (size % 512)) % 512)
                skipFully(stream, size + pad)
            }
        }
        entries
    }

    override suspend fun testPassword(source: Uri, password: String): Boolean = true

    override fun extract(source: Uri, destDir: Uri, password: String?): Flow<ArchiveProgress> = flow {
        try {
            val outRoot = File(destDir.path ?: destDir.toString())
            if (!outRoot.exists()) outRoot.mkdirs()
            val canonicalRoot = outRoot.canonicalPath + File.separator

            if (isStandaloneGzip) {
                val baseName = (source.lastPathSegment ?: "file.gz")
                    .substringAfterLast('/')
                    .removeSuffix(".gz")
                    .ifBlank { "extracted_file" }
                val target = File(outRoot, sanitizeSegment(baseName))
                emit(ArchiveProgress.Running(0, 1, target.name))
                openStream(source).use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) }
                }
                emit(ArchiveProgress.Complete(outRoot.absolutePath))
                return@flow
            }

            var extractedCount = 0
            openStream(source).use { stream ->
                val header = ByteArray(512)
                val buf = ByteArray(64 * 1024)
                var pendingLongName: String? = null
                while (readFully(stream, header) == 512) {
                    if (header.all { it == 0.toByte() }) break
                    val rawName = parseTarString(header, 0, 100)
                    val prefix = parseTarString(header, 345, 155)
                    val size = parseOctal(header, 124, 12)
                    val typeFlag = header[156].toInt().toChar()
                    val pad = ((512 - (size % 512)) % 512)

                    if (typeFlag == 'L') {
                        // GNU LongLink filename
                        val nameBytes = ByteArray(size.toInt().coerceAtLeast(0))
                        readFully(stream, nameBytes)
                        skipFully(stream, pad)
                        pendingLongName = String(nameBytes, Charsets.UTF_8).trimEnd('\u0000')
                        continue
                    }

                    val fullName = (pendingLongName ?: if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName)
                    pendingLongName = null

                    if (fullName.isBlank() || typeFlag == 'x' || typeFlag == 'g') {
                        skipFully(stream, size + pad)
                        continue
                    }

                    val target = File(outRoot, fullName)
                    val canonicalTarget = target.canonicalPath
                    if (!canonicalTarget.startsWith(canonicalRoot) && canonicalTarget != outRoot.canonicalPath) {
                        // Block ZipSlip / path traversal
                        skipFully(stream, size + pad)
                        continue
                    }

                    emit(ArchiveProgress.Running(extractedCount, extractedCount + 1, target.name))
                    if (typeFlag == '5' || fullName.endsWith("/")) {
                        target.mkdirs()
                        skipFully(stream, size + pad)
                    } else {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out ->
                            var remaining = size
                            while (remaining > 0L) {
                                val toRead = minOf(remaining, buf.size.toLong()).toInt()
                                val n = stream.read(buf, 0, toRead)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                remaining -= n
                            }
                        }
                        skipFully(stream, pad)
                        extractedCount++
                    }
                }
            }
            emit(ArchiveProgress.Complete(outRoot.absolutePath))
        } catch (e: Exception) {
            emit(ArchiveProgress.Failed(e.localizedMessage ?: "TAR extraction failed"))
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun create(sources: List<Uri>, destArchive: Uri): Flow<ArchiveProgress> = flow {
        emit(ArchiveProgress.Failed("Use encrypted ZIP creation for creating new archives."))
    }

    private fun sanitizeSegment(name: String): String =
        name.replace("..", "_").replace('/', '_').replace('\\', '_').ifBlank { "file" }

    private fun parseTarString(buf: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = (offset + length).coerceAtMost(buf.size)
        while (end < limit && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8).trim()
    }

    private fun parseOctal(buf: ByteArray, offset: Int, length: Int): Long {
        val raw = parseTarString(buf, offset, length)
        if (raw.isEmpty()) return 0L
        return try {
            raw.toLong(8)
        } catch (_: NumberFormatException) {
            0L
        }
    }

    private fun readFully(stream: InputStream, target: ByteArray): Int {
        var total = 0
        while (total < target.size) {
            val n = stream.read(target, total, target.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun skipFully(stream: InputStream, count: Long) {
        var remaining = count
        val discard = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val r = stream.read(discard, 0, minOf(remaining, discard.size.toLong()).toInt())
                if (r <= 0) break
                remaining -= r
            }
        }
    }
}
