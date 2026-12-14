package com.filo.filemanager.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.system.Os
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.filo.filemanager.FileItem
import com.filo.filemanager.ui.formatSize
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Helper for Storage Access Framework (SAF) tree URIs used when removable USB OTG / SD drives
 * require scoped document-tree access on Android 11+.
 *
 * Location format: "saf_doc::<urlEncodedTreeUri>::<urlEncodedDocumentId>"
 * where documentId == "ROOT" resolves to DocumentsContract.getTreeDocumentId(treeUri).
 */
object SafStorageHelper {
    private const val PREFIX = "saf_doc::"
    private const val PREFS_NAME = "sift_prefs"
    private const val KEY_PREFIX = "saf_tree_uri_"

    fun isSafLocation(location: String): Boolean = location.startsWith(PREFIX)

    fun makeSafLocation(treeUri: Uri, documentId: String = "ROOT"): String {
        return "$PREFIX${Uri.encode(treeUri.toString())}::${Uri.encode(documentId)}"
    }

    fun parseSafLocation(location: String): Pair<Uri, String>? {
        if (!location.startsWith(PREFIX)) return null
        val rest = location.removePrefix(PREFIX)
        val sep = rest.indexOf("::")
        if (sep <= 0) return null
        val encodedTree = rest.substring(0, sep)
        val encodedDoc = rest.substring(sep + 2)
        val treeUri = runCatching { Uri.parse(Uri.decode(encodedTree)) }.getOrNull() ?: return null
        val rawDocId = Uri.decode(encodedDoc)
        val docId = if (rawDocId == "ROOT" || rawDocId.isBlank()) {
            runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        } else {
            rawDocId
        }
        return treeUri to docId
    }

    fun isSafRootLocation(location: String): Boolean {
        val parsed = parseSafLocation(location) ?: return false
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(parsed.first) }.getOrNull()
        return parsed.second == rootDocId || location.endsWith("::ROOT")
    }

    fun toContentUri(location: String): Uri? {
        val (treeUri, docId) = parseSafLocation(location) ?: return null
        return runCatching {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        }.getOrNull()
    }

    fun getPersistedTreeUri(context: Context, uuid: String?, volumeKey: String): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val persistedUris = runCatching {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        }.getOrDefault(emptySet())

        val candidateKeys = buildList {
            if (!uuid.isNullOrBlank()) add("$KEY_PREFIX$uuid")
            add("$KEY_PREFIX$volumeKey")
        }
        for (k in candidateKeys) {
            val saved = prefs.getString(k, null) ?: continue
            if (saved in persistedUris) return saved
        }
        // Fallback: match persisted URI containing uuid in tree document ID
        if (!uuid.isNullOrBlank()) {
            val matched = persistedUris.firstOrNull { uriStr ->
                val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uriStr)) }.getOrNull().orEmpty()
                docId.startsWith("$uuid:") || docId.equals(uuid, ignoreCase = true)
            }
            if (matched != null) {
                prefs.edit().putString("$KEY_PREFIX$uuid", matched).apply()
                return matched
            }
        }
        return null
    }

    fun persistTreeUri(context: Context, uuid: String?, volumeKey: String, uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: Exception) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (!uuid.isNullOrBlank()) {
            prefs.putString("$KEY_PREFIX$uuid", uri.toString())
        }
        prefs.putString("$KEY_PREFIX$volumeKey", uri.toString())
        prefs.apply()
    }

    fun queryTreeCapacityGb(context: Context, treeUri: Uri): Pair<Float, Float>? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            // Some DocumentsProviders expose capacity via statvfs on the root document FD
            context.contentResolver.openFileDescriptor(docUri, "r")?.use { pfd ->
                val st = Os.fstatvfs(pfd.fileDescriptor)
                val total = st.f_blocks.toDouble() * st.f_frsize.toDouble()
                val free = st.f_bavail.toDouble() * st.f_frsize.toDouble()
                if (total > 0.0) {
                    val div = 1024.0 * 1024.0 * 1024.0
                    (total / div).toFloat() to (free / div).toFloat()
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun listSafFiles(
        context: Context,
        location: String,
        showHidden: Boolean,
        pinned: Set<String>,
        locked: Set<String>,
        dateFormat: SimpleDateFormat
    ): List<FileItem> {
        val (treeUri, parentDocId) = parseSafLocation(location) ?: return emptyList()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val items = ArrayList<FileItem>(64)
        var idCounter = 1

        try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                    if (!showHidden && name.startsWith(".")) continue

                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val isFolder = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val sizeBytes = if (!isFolder && sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val lastMod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L

                    val fullSafPath = makeSafLocation(treeUri, docId)
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
                    val type = resolveFileType(isFolder, ext, mime)
                    val kind = when (type) {
                        "folder" -> "folder"
                        "image", "video", "audio" -> "media"
                        "archive" -> "archive"
                        "doc" -> "doc"
                        else -> "file"
                    }
                    val sizeStr = if (isFolder) "--" else formatSize(sizeBytes)
                    val changedStr = if (lastMod > 0L) dateFormat.format(Date(lastMod)) else "Unknown"

                    items.add(
                        FileItem(
                            id = idCounter++,
                            path = fullSafPath,
                            name = name,
                            type = type,
                            kind = kind,
                            size = sizeStr,
                            changed = changedStr,
                            owner = "USB / External",
                            isPinned = pinned.contains(fullSafPath),
                            isLocked = locked.contains(fullSafPath),
                            isEmptyFolder = false,
                            sizeBytes = sizeBytes,
                            lastModified = lastMod
                        )
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("SafStorageHelper", "Error listing SAF folder $location", e)
        }
        return items
    }

    fun getFileName(safLocation: String): String {
        val (_, docId) = parseSafLocation(safLocation) ?: return "Item"
        return docId.substringAfterLast('/').substringAfterLast(':').ifBlank { "Item" }
    }

    fun createFolder(context: Context, parentLocation: String, name: String): Boolean {
        val (treeUri, parentDocId) = parseSafLocation(parentLocation) ?: return false
        return try {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
            ) != null
        } catch (e: Exception) {
            android.util.Log.e("SafStorageHelper", "createFolder failed", e)
            false
        }
    }

    fun createFile(context: Context, parentLocation: String, name: String): Boolean {
        val (treeUri, parentDocId) = parseSafLocation(parentLocation) ?: return false
        val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        return try {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            DocumentsContract.createDocument(context.contentResolver, parentUri, mime, name) != null
        } catch (e: Exception) {
            android.util.Log.e("SafStorageHelper", "createFile failed", e)
            false
        }
    }

    fun rename(context: Context, safLocation: String, newName: String): Boolean {
        val (treeUri, docId) = parseSafLocation(safLocation) ?: return false
        return try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            DocumentsContract.renameDocument(context.contentResolver, docUri, newName) != null
        } catch (e: Exception) {
            android.util.Log.e("SafStorageHelper", "rename failed", e)
            false
        }
    }

    fun delete(context: Context, safLocation: String): Boolean {
        val (treeUri, docId) = parseSafLocation(safLocation) ?: return false
        return try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            DocumentsContract.deleteDocument(context.contentResolver, docUri)
        } catch (e: Exception) {
            android.util.Log.e("SafStorageHelper", "delete failed", e)
            false
        }
    }

    suspend fun copyFilesToSaf(
        context: Context,
        sourcePaths: List<String>,
        destSafLocation: String,
        onProgress: (Float) -> Unit,
        checkPause: suspend () -> Unit,
        deleteSourceAfter: Boolean = false
    ) {
        val (destTreeUri, destDocId) = parseSafLocation(destSafLocation) ?: return
        val destDoc = DocumentFile.fromTreeUri(context, destTreeUri)?.let { root ->
            val targetUri = DocumentsContract.buildDocumentUriUsingTree(destTreeUri, destDocId)
            DocumentFile.fromSingleUri(context, targetUri) ?: root
        } ?: return

        val totalCount = sourcePaths.size.coerceAtLeast(1)
        sourcePaths.forEachIndexed { idx, srcPath ->
            checkPause()
            val ok = if (isSafLocation(srcPath)) {
                val (srcTree, srcDocId) = parseSafLocation(srcPath) ?: return@forEachIndexed
                val srcUri = DocumentsContract.buildDocumentUriUsingTree(srcTree, srcDocId)
                val srcDoc = DocumentFile.fromTreeUri(context, srcTree)?.findOrBuild(context, srcUri, srcDocId)
                if (srcDoc != null) {
                    copyDocumentFileToDocumentFile(context, srcDoc, destTreeUri, destDocId, checkPause)
                } else false
            } else {
                val srcFile = File(srcPath)
                if (srcFile.exists()) {
                    copyLocalFileToSaf(context, srcFile, destTreeUri, destDocId, checkPause)
                } else false
            }
            if (ok && deleteSourceAfter) {
                if (isSafLocation(srcPath)) delete(context, srcPath) else File(srcPath).deleteRecursively()
            }
            onProgress(((idx + 1).toFloat() / totalCount.toFloat()).coerceIn(0f, 1f))
            val _ignore = destDoc // keep reference resolved cleanly
        }
    }

    suspend fun copySafToLocal(
        context: Context,
        safPath: String,
        destDir: File,
        checkPause: suspend () -> Unit,
        deleteSourceAfter: Boolean = false
    ): Boolean {
        val (srcTree, srcDocId) = parseSafLocation(safPath) ?: return false
        val srcDoc = DocumentFile.fromTreeUri(context, srcTree)?.findOrBuild(
            context,
            DocumentsContract.buildDocumentUriUsingTree(srcTree, srcDocId),
            srcDocId
        ) ?: return false
        val name = srcDoc.name ?: getFileName(safPath)
        val target = File(destDir, name)
        val ok = copyDocumentFileToLocal(context, srcDoc, target, checkPause)
        if (ok && deleteSourceAfter) {
            delete(context, safPath)
        }
        return ok
    }

    fun stageSafFileToCache(context: Context, safPath: String, displayName: String): File? {
        val contentUri = toContentUri(safPath) ?: return null
        return try {
            val cacheFolder = File(context.cacheDir, "saf_preview").apply { mkdirs() }
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "preview_file" }
            val outFile = File(cacheFolder, "${safPath.hashCode().toUInt()}_$safeName")
            context.contentResolver.openInputStream(contentUri)?.use { input ->
                outFile.outputStream().use { out ->
                    input.copyTo(out, bufferSize = 16 * 1024)
                }
            } ?: return null
            outFile
        } catch (e: Exception) {
            android.util.Log.e("SafStorageHelper", "stageSafFileToCache failed", e)
            null
        }
    }

    private fun DocumentFile.findOrBuild(context: Context, docUri: Uri, docId: String): DocumentFile? {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(this.uri) }.getOrNull()
        if (docId == rootId) return this
        // Build single DocumentFile for file; for folders list via ContentResolver
        return DocumentFile.fromTreeUri(context, docUri) ?: DocumentFile.fromSingleUri(context, docUri)
    }

    private suspend fun copyLocalFileToSaf(
        context: Context,
        src: File,
        destTreeUri: Uri,
        destParentDocId: String,
        checkPause: suspend () -> Unit
    ): Boolean {
        checkPause()
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(destTreeUri, destParentDocId)
        if (src.isDirectory) {
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                src.name
            ) ?: return false
            val newDocId = DocumentsContract.getDocumentId(createdUri)
            src.listFiles()?.forEach { child ->
                if (!copyLocalFileToSaf(context, child, destTreeUri, newDocId, checkPause)) return false
            }
            return true
        } else {
            val ext = src.extension.lowercase(Locale.getDefault())
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                mime,
                src.name
            ) ?: return false
            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                src.inputStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buf).also { read = it } >= 0) {
                        checkPause()
                        out.write(buf, 0, read)
                    }
                }
            } ?: return false
            return true
        }
    }

    private suspend fun copyDocumentFileToDocumentFile(
        context: Context,
        src: DocumentFile,
        destTreeUri: Uri,
        destParentDocId: String,
        checkPause: suspend () -> Unit
    ): Boolean {
        checkPause()
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(destTreeUri, destParentDocId)
        val name = src.name ?: "item"
        if (src.isDirectory) {
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
            ) ?: return false
            val newDocId = DocumentsContract.getDocumentId(createdUri)
            for (child in src.listFiles()) {
                if (!copyDocumentFileToDocumentFile(context, child, destTreeUri, newDocId, checkPause)) return false
            }
            return true
        } else {
            val mime = src.type ?: "application/octet-stream"
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                mime,
                name
            ) ?: return false
            context.contentResolver.openInputStream(src.uri)?.use { input ->
                context.contentResolver.openOutputStream(createdUri)?.use { out ->
                    val buf = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buf).also { read = it } >= 0) {
                        checkPause()
                        out.write(buf, 0, read)
                    }
                } ?: return false
            } ?: return false
            return true
        }
    }

    private suspend fun copyDocumentFileToLocal(
        context: Context,
        src: DocumentFile,
        dest: File,
        checkPause: suspend () -> Unit
    ): Boolean {
        checkPause()
        if (src.isDirectory) {
            dest.mkdirs()
            for (child in src.listFiles()) {
                val childName = child.name ?: continue
                if (!copyDocumentFileToLocal(context, child, File(dest, childName), checkPause)) return false
            }
            return true
        } else {
            dest.parentFile?.mkdirs()
            context.contentResolver.openInputStream(src.uri)?.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buf).also { read = it } >= 0) {
                        checkPause()
                        out.write(buf, 0, read)
                    }
                }
            } ?: return false
            return true
        }
    }

    private fun resolveFileType(isFolder: Boolean, ext: String, mime: String?): String {
        if (isFolder) return "folder"
        return when {
            ext in setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg") ||
                mime?.startsWith("image/") == true -> "image"
            ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "ts", "m4v") ||
                mime?.startsWith("video/") == true -> "video"
            ext in setOf("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus", "wma") ||
                mime?.startsWith("audio/") == true -> "audio"
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") -> "archive"
            ext in setOf(
                "pdf", "doc", "docx", "txt", "json", "xls", "xlsx", "xlsm", "ods",
                "ppt", "pptx", "pptm", "pps", "ppsx", "odp", "csv", "tsv", "rtf", "odt", "md", "xml", "html", "htm"
            ) -> "doc"
            ext in setOf("apk", "xapk", "apks") -> "apk"
            else -> "file"
        }
    }
}
