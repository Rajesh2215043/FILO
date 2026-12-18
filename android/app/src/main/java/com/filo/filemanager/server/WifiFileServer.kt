package com.filo.filemanager.server

import android.content.Context
import android.os.Environment
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale

/**
 * Lightweight LAN-only HTTP file server ("Access from PC") built on already-bundled NanoHTTPD.
 * Protected with a randomly generated 4-digit PIN and strict canonical path sandboxing.
 */
class WifiFileServer(
    port: Int = 8080,
    val pin: String = generatePin(),
    private val rootDir: File = Environment.getExternalStorageDirectory()
) : NanoHTTPD(port) {

    private val canonicalRoot: String = rootDir.canonicalPath

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        val params = session.parameters

        // Check PIN cookie or query param
        val suppliedPin = params["pin"]?.firstOrNull()
            ?: session.cookies.read("filo_pin")
        if (uri == "/login" && session.method == Method.POST) {
            val files = HashMap<String, String>()
            runCatching { session.parseBody(files) }
            val posted = session.parameters["pin"]?.firstOrNull()?.trim()
            return if (posted == pin) {
                session.cookies.set("filo_pin", pin, 1)
                val resp = newFixedLengthResponse(Response.Status.REDIRECT, MIME_HTML, "")
                resp.addHeader("Location", "/")
                resp
            } else {
                newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_HTML, renderLoginPage("Incorrect PIN"))
            }
        }
        if (suppliedPin != pin) {
            return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_HTML, renderLoginPage(null))
        }
        if (params["pin"]?.firstOrNull() == pin) {
            session.cookies.set("filo_pin", pin, 1)
        }

        // Upload handler
        if (uri == "/upload" && session.method == Method.POST) {
            return handleUpload(session)
        }

        // Create folder handler
        if (uri == "/mkdir" && session.method == Method.POST) {
            val files = HashMap<String, String>()
            runCatching { session.parseBody(files) }
            val relParent = session.parameters["path"]?.firstOrNull().orEmpty()
            val folderName = session.parameters["name"]?.firstOrNull()?.trim().orEmpty()
            val parent = resolveSafe(relParent)
            if (parent != null && parent.isDirectory && folderName.isNotEmpty() && !folderName.contains("/") && !folderName.contains("..")) {
                File(parent, folderName).mkdirs()
            }
            val resp = newFixedLengthResponse(Response.Status.REDIRECT, MIME_HTML, "")
            resp.addHeader("Location", "/browse?path=${urlEnc(relParent)}")
            return resp
        }

        // Delete handler
        if (uri == "/delete" && session.method == Method.POST) {
            val files = HashMap<String, String>()
            runCatching { session.parseBody(files) }
            val relTarget = session.parameters["path"]?.firstOrNull().orEmpty()
            val target = resolveSafe(relTarget)
            val parentRel = relTarget.substringBeforeLast('/', "")
            if (target != null && target.exists() && target.canonicalPath != canonicalRoot) {
                target.deleteRecursively()
            }
            val resp = newFixedLengthResponse(Response.Status.REDIRECT, MIME_HTML, "")
            resp.addHeader("Location", "/browse?path=${urlEnc(parentRel)}")
            return resp
        }

        // Download file
        if (uri == "/download") {
            val relPath = params["path"]?.firstOrNull().orEmpty()
            val target = resolveSafe(relPath) ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Forbidden")
            if (!target.exists() || !target.isFile) {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File not found")
            }
            val mime = guessMime(target.name)
            val resp = newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(target), target.length())
            resp.addHeader("Content-Disposition", "attachment; filename=\"${target.name.replace("\"", "_")}\"")
            return resp
        }

        // Browse directory (default)
        val relPath = params["path"]?.firstOrNull().orEmpty()
        val dir = resolveSafe(relPath) ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Forbidden")
        if (!dir.exists() || !dir.isDirectory) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Folder not found")
        }
        return newFixedLengthResponse(Response.Status.OK, MIME_HTML, renderDirectoryHtml(dir, relPath))
    }

    private fun handleUpload(session: IHTTPSession): Response {
        val tempFiles = HashMap<String, String>()
        try {
            session.parseBody(tempFiles)
        } catch (e: Exception) {
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Upload error: ${e.message}")
        }
        val relDir = session.parameters["path"]?.firstOrNull().orEmpty()
        val destDir = resolveSafe(relDir) ?: return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Forbidden")
        val uploadedName = session.parameters["file"]?.firstOrNull()?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.replace("..", "_") ?: "upload_${System.currentTimeMillis()}"
        val tmpPath = tempFiles["file"]
        if (tmpPath != null && destDir.isDirectory) {
            val outFile = File(destDir, uploadedName)
            File(tmpPath).inputStream().use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output, 64 * 1024) }
            }
        }
        val resp = newFixedLengthResponse(Response.Status.REDIRECT, MIME_HTML, "")
        resp.addHeader("Location", "/browse?path=${urlEnc(relDir)}")
        return resp
    }

    private fun resolveSafe(relPath: String): File? {
        val cleaned = relPath.trimStart('/', '\\')
        val candidate = if (cleaned.isEmpty()) rootDir else File(rootDir, cleaned)
        val canonical = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        return if (canonical == canonicalRoot || canonical.startsWith(canonicalRoot + File.separator)) candidate else null
    }

    private fun renderLoginPage(error: String?): String = """
        <!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
        <title>FILO Wi-Fi Access</title>
        <style>
          body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0f1117;color:#eef2ff;font-family:system-ui,-apple-system,sans-serif}
          .card{background:#181b25;border:1px solid #2b3142;border-radius:18px;padding:28px;width:min(340px,90vw);text-align:center}
          input{width:100%;box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #394158;background:#0f1117;color:#fff;font-size:18px;text-align:center;letter-spacing:6px;margin:14px 0}
          button{width:100%;padding:12px;border:0;border-radius:10px;background:#4f8cff;color:#fff;font-weight:600;font-size:15px;cursor:pointer}
          .err{color:#fb7185;font-size:13px}
        </style></head><body><div class="card">
        <h2>FILO Wi-Fi Access</h2><p style="color:#9aa4be;font-size:13px">Enter the 4-digit PIN shown on your phone</p>
        ${if (error != null) "<p class='err'>$error</p>" else ""}
        <form method="POST" action="/login"><input name="pin" type="password" inputmode="numeric" maxlength="8" autofocus placeholder="••••"/><button type="submit">Unlock</button></form>
        </div></body></html>
    """.trimIndent()

    private fun renderDirectoryHtml(dir: File, relPath: String): String {
        val children = dir.listFiles().orEmpty()
            .filter { !it.name.startsWith(".filo_") }
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
        val parentRel = relPath.trim('/').substringBeforeLast('/', "")
        val showUp = relPath.trim('/').isNotEmpty()
        val rows = StringBuilder()
        if (showUp) {
            rows.append("<tr><td colspan='3'><a href='/browse?path=${urlEnc(parentRel)}'>⬆ .. (Parent folder)</a></td></tr>")
        }
        for (f in children) {
            val childRel = if (relPath.trim('/').isEmpty()) f.name else "${relPath.trim('/')}/${f.name}"
            val safeName = escapeHtml(f.name)
            if (f.isDirectory) {
                rows.append("<tr><td><a href='/browse?path=${urlEnc(childRel)}'>📁 $safeName</a></td><td>Folder</td><td><form style='display:inline' method='POST' action='/delete'><input type='hidden' name='path' value='${escapeHtml(childRel)}'/><button class='del' type='submit'>Delete</button></form></td></tr>")
            } else {
                rows.append("<tr><td><a href='/download?path=${urlEnc(childRel)}'>📄 $safeName</a></td><td>${humanSize(f.length())}</td><td><form style='display:inline' method='POST' action='/delete'><input type='hidden' name='path' value='${escapeHtml(childRel)}'/><button class='del' type='submit'>Delete</button></form></td></tr>")
            }
        }
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>FILO — /${escapeHtml(relPath)}</title>
            <style>
              body{margin:0;background:#0f1117;color:#eef2ff;font-family:system-ui,-apple-system,sans-serif;padding:20px}
              .wrap{max-width:960px;margin:auto}
              .bar{display:flex;flex-wrap:wrap;gap:10px;align-items:center;justify-content:space-between;background:#181b25;border:1px solid #2b3142;border-radius:14px;padding:14px 18px;margin-bottom:14px}
              table{width:100%;border-collapse:collapse;background:#181b25;border:1px solid #2b3142;border-radius:14px;overflow:hidden}
              td,th{padding:11px 14px;border-bottom:1px solid #232838;text-align:left;font-size:14px}
              a{color:#93c5fd;text-decoration:none}a:hover{text-decoration:underline}
              button{background:#4f8cff;color:#fff;border:0;border-radius:8px;padding:7px 12px;cursor:pointer;font-size:13px}
              .del{background:#e11d48;padding:4px 9px;font-size:12px}
              input[type=text],input[type=file]{background:#0f1117;color:#eef2ff;border:1px solid #394158;border-radius:8px;padding:6px 10px}
            </style></head><body><div class="wrap">
            <div class="bar"><div><strong>FILO Wi-Fi Server</strong> · <span style="color:#9aa4be">/${escapeHtml(relPath)}</span></div>
            <div style="display:flex;flex-wrap:wrap;gap:8px">
              <form method="POST" action="/upload?path=${urlEnc(relPath)}" enctype="multipart/form-data"><input type="file" name="file" required/> <button type="submit">Upload</button></form>
              <form method="POST" action="/mkdir"><input type="hidden" name="path" value="${escapeHtml(relPath)}"/><input type="text" name="name" placeholder="New folder" required/> <button type="submit">Create</button></form>
            </div></div>
            <table><tr><th>Name</th><th>Size</th><th>Action</th></tr>$rows</table>
            </div></body></html>
        """.trimIndent()
    }

    private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun escapeHtml(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun humanSize(b: Long): String = when {
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", b / 1024.0)
        b < 1024 * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
    }
    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        "zip" -> "application/zip"
        "txt", "md", "json", "csv" -> "text/plain"
        else -> "application/octet-stream"
    }

    companion object {
        @Volatile
        private var instance: WifiFileServer? = null

        fun currentInstance(): WifiFileServer? = instance

        fun startServer(port: Int = 8080): WifiFileServer {
            stopServer()
            val server = WifiFileServer(port = port)
            server.start(SOCKET_READ_TIMEOUT, false)
            instance = server
            return server
        }

        fun stopServer() {
            runCatching { instance?.stop() }
            instance = null
        }

        fun generatePin(): String = String.format(Locale.US, "%04d", SecureRandom().nextInt(10000))

        fun getLocalIpAddress(@Suppress("UNUSED_PARAMETER") context: Context): String? {
            return try {
                NetworkInterface.getNetworkInterfaces().asSequence()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { it.inetAddresses.asSequence() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?.hostAddress
            } catch (_: Exception) {
                null
            }
        }
    }
}
