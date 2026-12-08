package com.filo.filemanager.cast

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import com.filo.filemanager.ui.getMimeTypeForFile
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class HostedCastMedia(
    val url: String,
    val mimeType: String,
    val displayName: String,
    val sizeBytes: Long
)

private sealed class HostedEntry {
    abstract val mimeType: String
    abstract val name: String

    data class LocalFile(
        val file: File,
        override val mimeType: String,
        override val name: String
    ) : HostedEntry()

    data class ContentUri(
        val appContext: Context,
        val uri: Uri,
        val sizeBytes: Long,
        override val mimeType: String,
        override val name: String
    ) : HostedEntry()

    data class MemoryBytes(
        val bytes: ByteArray,
        override val mimeType: String,
        override val name: String
    ) : HostedEntry()
}

/**
 * Embedded HTTP media server with RFC 7233 byte-range support for streaming local
 * images, audio, and video files from the device to Chromecast / Google Cast receivers.
 */
object CastMediaHttpServer {
    private val secretToken: String = UUID.randomUUID().toString().replace("-", "")
    private val entries = ConcurrentHashMap<String, HostedEntry>()
    private val pathToId = ConcurrentHashMap<String, String>()

    @Volatile
    private var server: InternalHttpServer? = null
    private val startLock = Any()

    fun ensureStarted(context: Context): String? {
        val ip = resolveLanIpAddress(context) ?: return null
        val port = ensureServerBound() ?: return null
        return "http://$ip:$port"
    }

    private fun ensureServerBound(): Int? {
        synchronized(startLock) {
            val existing = server
            if (existing != null && existing.isAlive) {
                return existing.listeningPort
            }
            return try {
                val created = InternalHttpServer()
                created.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                server = created
                created.listeningPort
            } catch (e: Exception) {
                android.util.Log.e("CastMediaHttpServer", "Failed to start local HTTP cast server", e)
                null
            }
        }
    }

    fun hasLanNetwork(context: Context): Boolean = resolveLanIpAddress(context) != null

    fun resolveLanIpAddress(context: Context): String? {
        try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                val activeNetwork = cm.activeNetwork
                val caps = cm.getNetworkCapabilities(activeNetwork)
                val isLanCapable = caps != null && (
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    )
                if (isLanCapable) {
                    val linkProps = cm.getLinkProperties(activeNetwork)
                    val ipv4 = linkProps?.linkAddresses
                        ?.map { it.address }
                        ?.firstOrNull { addr ->
                            addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress
                        }
                    if (ipv4 != null) return ipv4.hostAddress
                }
            }
        } catch (_: Exception) {}

        // Fallback enumeration (e.g. Wi-Fi hotspot or OEM network interfaces)
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallbackSiteLocal: String? = null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase(Locale.US)
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun")) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        if (name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("ap")) {
                            return addr.hostAddress
                        }
                        if (fallbackSiteLocal == null) {
                            fallbackSiteLocal = addr.hostAddress
                        }
                    }
                }
            }
            fallbackSiteLocal
        } catch (_: Exception) {
            null
        }
    }

    fun registerMedia(
        context: Context,
        path: String,
        preferredMimeType: String? = null,
        transcodeHeifImages: Boolean = false
    ): Result<HostedCastMedia> {
        val baseUrl = ensureStarted(context)
            ?: return Result.failure(
                IllegalStateException("Connect to the same Wi-Fi network as your Cast device to cast local files.")
            )

        if (path.startsWith("http://") || path.startsWith("https://")) {
            val fileName = Uri.parse(path).lastPathSegment ?: "media"
            val mime = preferredMimeType ?: getMimeTypeForFile(fileName)
            return Result.success(HostedCastMedia(path, mime, fileName, 0L))
        }

        val appCtx = context.applicationContext
        if (path.startsWith("content://")) {
            val uri = Uri.parse(path)
            val name = resolveUriDisplayName(appCtx, uri) ?: "media"
            var mime = preferredMimeType ?: appCtx.contentResolver.getType(uri) ?: getMimeTypeForFile(name)
            if (mime == "*/*") mime = getMimeTypeForFile(name)
            val size = resolveUriSize(appCtx, uri)
            val id = pathToId.getOrPut(path) { UUID.randomUUID().toString().take(12) }
            entries[id] = HostedEntry.ContentUri(appCtx, uri, size, mime, name)
            val encodedName = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
            return Result.success(HostedCastMedia("$baseUrl/cast/$secretToken/$id/$encodedName", mime, name, size))
        }

        val file = File(path)
        if (!file.exists() || !file.canRead()) {
            return Result.failure(IllegalStateException("File is missing or cannot be read: ${file.name}"))
        }

        val ext = file.extension.lowercase(Locale.US)
        if (transcodeHeifImages && (ext == "heic" || ext == "heif")) {
            val jpegBytes = transcodeImageToJpeg(file)
            if (jpegBytes != null) {
                val jpegName = file.nameWithoutExtension + ".jpg"
                val id = pathToId.getOrPut("heif:$path") { UUID.randomUUID().toString().take(12) }
                entries[id] = HostedEntry.MemoryBytes(jpegBytes, "image/jpeg", jpegName)
                val encodedName = URLEncoder.encode(jpegName, "UTF-8").replace("+", "%20")
                return Result.success(
                    HostedCastMedia("$baseUrl/cast/$secretToken/$id/$encodedName", "image/jpeg", jpegName, jpegBytes.size.toLong())
                )
            }
        }

        var mime = preferredMimeType ?: getMimeTypeForFile(file.name)
        if (mime == "*/*") {
            mime = when (ext) {
                "ts", "m2ts" -> "video/mp2t"
                "3gp" -> "video/3gpp"
                "m4v" -> "video/mp4"
                "opus" -> "audio/ogg"
                else -> "application/octet-stream"
            }
        }

        val id = pathToId.getOrPut(file.absolutePath) { UUID.randomUUID().toString().take(12) }
        entries[id] = HostedEntry.LocalFile(file, mime, file.name)
        val encodedName = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
        return Result.success(
            HostedCastMedia(
                url = "$baseUrl/cast/$secretToken/$id/$encodedName",
                mimeType = mime,
                displayName = file.name,
                sizeBytes = file.length()
            )
        )
    }

    fun registerArtwork(context: Context, key: String, bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val baseUrl = ensureStarted(context) ?: return null
        val id = pathToId.getOrPut("art:$key") { UUID.randomUUID().toString().take(12) }
        entries[id] = HostedEntry.MemoryBytes(bytes, "image/jpeg", "cover.jpg")
        return "$baseUrl/cast/$secretToken/$id/cover.jpg"
    }

    fun stop() {
        synchronized(startLock) {
            try {
                server?.stop()
            } catch (_: Exception) {}
            server = null
            entries.clear()
            pathToId.clear()
        }
    }

    private fun transcodeImageToJpeg(file: File): ByteArray? {
        return try {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val out = java.io.ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            bitmap.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveUriDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun resolveUriSize(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length >= 0L) afd.length else 0L
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private class InternalHttpServer : NanoHTTPD("0.0.0.0", 0) {
        override fun serve(session: IHTTPSession): Response {
            if (session.method == Method.OPTIONS) {
                return newFixedLengthResponse(Response.Status.OK, "text/plain", "").apply {
                    addCorsHeaders(this)
                }
            }
            if (session.method != Method.GET && session.method != Method.HEAD) {
                return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, "text/plain", "Method Not Allowed")
            }

            // Expected: /cast/<secretToken>/<id>/<filename>
            val segments = session.uri.trimStart('/').split('/')
            if (segments.size < 3 || segments[0] != "cast" || segments[1] != secretToken) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "Forbidden")
            }

            val id = segments[2]
            val entry = entries[id]
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not Found")

            return try {
                serveEntry(session, entry, isHead = session.method == Method.HEAD)
            } catch (e: Exception) {
                android.util.Log.e("CastMediaHttpServer", "Failed serving cast entry", e)
                newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "Stream error")
            }
        }

        private fun serveEntry(session: IHTTPSession, entry: HostedEntry, isHead: Boolean): Response {
            val totalLength: Long
            val streamProvider: () -> InputStream?

            when (entry) {
                is HostedEntry.LocalFile -> {
                    if (!entry.file.exists()) {
                        return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "File not found")
                    }
                    totalLength = entry.file.length()
                    streamProvider = { FileInputStream(entry.file) }
                }
                is HostedEntry.ContentUri -> {
                    val resolvedLen = if (entry.sizeBytes > 0L) entry.sizeBytes else resolveUriSize(entry.appContext, entry.uri)
                    if (resolvedLen <= 0L) {
                        val rawStream = entry.appContext.contentResolver.openInputStream(entry.uri)
                            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Cannot open URI")
                        return newChunkedResponse(Response.Status.OK, entry.mimeType, rawStream).apply {
                            addCorsHeaders(this)
                        }
                    }
                    totalLength = resolvedLen
                    streamProvider = { entry.appContext.contentResolver.openInputStream(entry.uri) }
                }
                is HostedEntry.MemoryBytes -> {
                    totalLength = entry.bytes.size.toLong()
                    streamProvider = { ByteArrayInputStream(entry.bytes) }
                }
            }

            val rangeHeader = session.headers["range"] ?: session.headers["Range"]
            if (rangeHeader != null && rangeHeader.startsWith("bytes=") && totalLength > 0L) {
                val rangeSpec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
                val dashIdx = rangeSpec.indexOf('-')
                if (dashIdx >= 0) {
                    val startPart = rangeSpec.substring(0, dashIdx).trim()
                    val endPart = rangeSpec.substring(dashIdx + 1).trim()

                    val start: Long
                    val end: Long
                    if (startPart.isEmpty()) {
                        val suffixLen = endPart.toLongOrNull() ?: 0L
                        start = (totalLength - suffixLen).coerceAtLeast(0L)
                        end = totalLength - 1L
                    } else {
                        start = startPart.toLongOrNull() ?: 0L
                        val parsedEnd = endPart.toLongOrNull()
                        end = if (parsedEnd != null) minOf(parsedEnd, totalLength - 1L) else totalLength - 1L
                    }

                    if (start < 0L || start >= totalLength || start > end) {
                        return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", "").apply {
                            addHeader("Content-Range", "bytes */$totalLength")
                            addCorsHeaders(this)
                        }
                    }

                    val contentLength = end - start + 1L
                    if (isHead) {
                        return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, entry.mimeType, ByteArrayInputStream(ByteArray(0)), 0L).apply {
                            addHeader("Accept-Ranges", "bytes")
                            addHeader("Content-Range", "bytes $start-$end/$totalLength")
                            addHeader("Content-Length", contentLength.toString())
                            addCorsHeaders(this)
                        }
                    }

                    val rawStream = streamProvider()
                        ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Cannot open stream")
                    skipFully(rawStream, start)
                    val bounded = BoundedInputStream(rawStream, contentLength)
                    return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, entry.mimeType, bounded, contentLength).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Range", "bytes $start-$end/$totalLength")
                        addHeader("Content-Length", contentLength.toString())
                        addCorsHeaders(this)
                    }
                }
            }

            if (isHead) {
                return newFixedLengthResponse(Response.Status.OK, entry.mimeType, ByteArrayInputStream(ByteArray(0)), 0L).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Content-Length", totalLength.toString())
                    addCorsHeaders(this)
                }
            }

            val rawStream = streamProvider()
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Cannot open stream")
            return newFixedLengthResponse(Response.Status.OK, entry.mimeType, rawStream, totalLength).apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Content-Length", totalLength.toString())
                addCorsHeaders(this)
            }
        }

        private fun addCorsHeaders(response: Response) {
            response.addHeader("Access-Control-Allow-Origin", "*")
            response.addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
            response.addHeader("Access-Control-Allow-Headers", "Range, Content-Type, Accept")
        }

        private fun skipFully(input: InputStream, bytesToSkip: Long) {
            var remaining = bytesToSkip
            val skipBuf = ByteArray(8192)
            while (remaining > 0L) {
                val skipped = input.skip(remaining)
                if (skipped > 0L) {
                    remaining -= skipped
                } else {
                    val read = input.read(skipBuf, 0, minOf(skipBuf.size.toLong(), remaining).toInt())
                    if (read <= 0) break
                    remaining -= read
                }
            }
        }
    }

    private class BoundedInputStream(
        input: InputStream,
        private var remaining: Long
    ) : FilterInputStream(input) {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = super.read()
            if (b != -1) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val count = super.read(b, off, toRead)
            if (count > 0) remaining -= count
            return count
        }
    }
}
