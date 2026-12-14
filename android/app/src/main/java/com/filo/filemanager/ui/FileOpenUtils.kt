package com.filo.filemanager.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.focus.FocusManager
import androidx.core.content.FileProvider
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.AuthReason
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import java.io.File
import java.util.Locale

private val ARCHIVE_EXTENSIONS = setOf("zip", "rar", "tar", "gz", "bz2", "xz")
private val RICH_DOCUMENT_EXTENSIONS = setOf("docx", "doc", "rtf", "odt")
private val OFFICE_VIEWABLE_EXTENSIONS = setOf("pptx", "pptm", "ppt", "ppsx", "pps", "odp", "xlsx", "xlsm", "xls", "ods", "csv", "tsv")
val TEXT_VIEWABLE_EXTENSIONS = setOf(
    "txt", "json", "md", "markdown", "xml", "log",
    "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "css", "scss",
    "html", "htm", "yaml", "yml", "ini", "conf", "cfg", "properties",
    "toml", "sh", "bash", "zsh", "sql", "gradle", "env", "gitignore",
    "bat", "ps1", "c", "cpp", "h", "hpp", "rs", "go", "rb", "php", "swift", "pro"
)
private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts")

fun isArchiveFileName(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
    return ext in ARCHIVE_EXTENSIONS
}

private fun isExternalViewerPref(pref: String): Boolean {
    return pref == "Device default" || pref == "External"
}

fun handleFileOpen(
    file: FileItem,
    context: Context,
    state: AppState,
    focusManager: FocusManager,
    onAction: (AppAction) -> Unit
) {
    if (file.path.startsWith("/")) {
        onAction(AppAction.LogRecentAction(file.path, "Opened"))
    }
    val ext = file.name.substringAfterLast('.', "").lowercase(Locale.getDefault())

    if (ext == "pdf" || ext in RICH_DOCUMENT_EXTENSIONS || ext in OFFICE_VIEWABLE_EXTENSIONS || file.type == "image" || ext in TEXT_VIEWABLE_EXTENSIONS) {
        if (file.type == "image" && isExternalViewerPref(state.viewerImage)) {
            if (state.query.isNotEmpty()) {
                focusManager.clearFocus()
                onAction(AppAction.SetQuery(""))
            }
            openFileInExternalApp(context, file, "image/*")
        } else if (file.type != "image" && isExternalViewerPref(state.viewerTextPdf)) {
            if (state.query.isNotEmpty()) {
                focusManager.clearFocus()
                onAction(AppAction.SetQuery(""))
            }
            openFileInExternalApp(context, file, getMimeTypeForFile(file.name))
        } else {
            focusManager.clearFocus()
            onAction(AppAction.ViewFile(file))
            if (state.query.isNotEmpty()) {
                onAction(AppAction.SetQuery(""))
            }
        }
    } else if (file.path.startsWith("drive_id:")) {
        val id = file.path.removePrefix("drive_id:")
        val url = "https://drive.google.com/file/d/$id/view"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    } else if (file.type == "audio") {
        if (isExternalViewerPref(state.viewerMusic)) {
            openFileInExternalApp(context, file, "audio/*")
        } else {
            onAction(AppAction.PlayAudio(file))
        }
    } else if (file.type == "video" || ext in VIDEO_EXTENSIONS) {
        if (state.isAudioPlaying) {
            onAction(AppAction.ToggleAudioPlayback)
        }
        if (isExternalViewerPref(state.viewerVideo)) {
            if (state.query.isNotEmpty()) {
                focusManager.clearFocus()
                onAction(AppAction.SetQuery(""))
            }
            openFileInExternalApp(context, file, "video/*")
        } else {
            focusManager.clearFocus()
            onAction(AppAction.ViewFile(file))
            if (state.query.isNotEmpty()) {
                onAction(AppAction.SetQuery(""))
            }
        }
    } else if (file.name.endsWith(".apk", ignoreCase = true)) {
        try {
            val apkFile = if (com.filo.filemanager.data.SafStorageHelper.isSafLocation(file.path)) {
                com.filo.filemanager.data.SafStorageHelper.stageSafFileToCache(context, file.path, file.name) ?: File(file.path)
            } else {
                File(file.path)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            onAction(AppAction.ShowToast(context.getString(R.string.error_opening_apk, e.message ?: "")))
        }
    } else {
        openFileInExternalApp(context, file, "*/*")
    }
}

fun handleFileTapForPane(
    file: FileItem,
    state: AppState,
    context: Context,
    focusManager: FocusManager,
    onAction: (AppAction) -> Unit,
    onShowArchiveOptions: (FileItem) -> Unit
) {
    if (file.isLocked) {
        onAction(AppAction.RequestAuth(AuthReason.OPEN_FILE, file.path, fileId = file.id, folderName = file.name))
    } else if (isArchiveFileName(file.name)) {
        onShowArchiveOptions(file)
    } else {
        handleFileOpen(file, context, state, focusManager, onAction)
    }
}

fun getMimeTypeForFile(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.getDefault())
    val mapped = when (ext) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "doc" -> "application/msword"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "xlsm" -> "application/vnd.ms-excel.sheet.macroEnabled.12"
        "xls" -> "application/vnd.ms-excel"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "pptm" -> "application/vnd.ms-powerpoint.presentation.macroEnabled.12"
        "ppsx" -> "application/vnd.openxmlformats-officedocument.presentationml.slideshow"
        "ppt", "pps" -> "application/vnd.ms-powerpoint"
        "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "odp" -> "application/vnd.oasis.opendocument.presentation"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "rtf" -> "application/rtf"
        "epub" -> "application/epub+zip"
        "csv" -> "text/csv"
        "tsv" -> "text/tab-separated-values"
        "html", "htm" -> "text/html"
        "xml" -> "text/xml"
        "json" -> "application/json"
        "vcf" -> "text/x-vcard"
        "ics" -> "text/calendar"
        "txt", "log", "md", "markdown", "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "css", "scss", "sh", "bash", "zsh", "properties", "conf", "cfg", "ini", "yaml", "yml", "toml", "sql", "gradle", "env", "gitignore", "bat", "ps1", "c", "cpp", "h", "hpp", "rs", "go", "rb", "php", "swift", "pro" -> "text/plain"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "avif" -> "image/avif"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/mp4"
        "wma" -> "audio/x-ms-wma"
        "amr" -> "audio/amr"
        "aiff", "aif" -> "audio/aiff"
        "mka" -> "audio/x-matroska"
        "mid", "midi" -> "audio/midi"
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "wmv" -> "video/x-ms-wmv"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        "tar" -> "application/x-tar"
        "gz" -> "application/gzip"
        "bz2" -> "application/x-bzip2"
        "xz" -> "application/x-xz"
        "apk", "apks", "xapk" -> "application/vnd.android.package-archive"
        else -> null
    }
    if (mapped != null) return mapped
    if (ext.isNotEmpty()) {
        val systemMime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (!systemMime.isNullOrBlank()) return systemMime
    }
    return "*/*"
}

fun openFileInExternalApp(
    context: Context,
    file: FileItem,
    defaultMime: String = "*/*",
    onShowToast: ((String) -> Unit)? = null
) {
    fun notifyUser(msg: String) {
        if (onShowToast != null) {
            onShowToast(msg)
        } else {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    try {
        if (file.path.startsWith("drive_id:")) {
            val id = file.path.removePrefix("drive_id:")
            val driveIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com/file/d/$id/view")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(driveIntent)
            return
        }

        val uri: Uri = when {
            file.path.startsWith("content://") -> Uri.parse(file.path)
            com.filo.filemanager.data.SafStorageHelper.isSafLocation(file.path) -> {
                com.filo.filemanager.data.SafStorageHelper.toContentUri(file.path) ?: run {
                    notifyUser("Unable to resolve external storage file URI")
                    return
                }
            }
            file.path.startsWith("/") -> {
                val localFile = File(file.path)
                if (!localFile.exists()) {
                    notifyUser("File no longer exists on storage")
                    return
                }
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", localFile)
            }
            else -> {
                notifyUser("Download or open this file locally to use Open With")
                return
            }
        }

        val resolvedMime = getMimeTypeForFile(file.name)
        val mimeType = when {
            resolvedMime != "*/*" -> resolvedMime
            defaultMime != "*/*" -> defaultMime
            else -> context.contentResolver.getType(uri) ?: "*/*"
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val pm = context.packageManager
        val compatibleApps = pm.queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        if (compatibleApps.isEmpty() && mimeType != "*/*") {
            // Retry with generic category MIME (e.g. audio/*, video/*, image/*, text/*) if specific subtype had no handler
            val broadType = mimeType.substringBefore('/', "")
            val fallbackMime = if (broadType in setOf("audio", "video", "image", "text")) "$broadType/*" else null
            if (fallbackMime != null) {
                val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, fallbackMime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (pm.queryIntentActivities(fallbackIntent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()) {
                    val chooser = Intent.createChooser(fallbackIntent, "Open with").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(chooser)
                    return
                }
            }
        }

        if (compatibleApps.isEmpty()) {
            val ext = file.name.substringAfterLast('.', "").uppercase(Locale.getDefault())
            val label = if (ext.isNotEmpty()) "$ext file" else "this file"
            notifyUser("No compatible app found to open $label")
            return
        }

        val chooser = Intent.createChooser(intent, "Open with").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    } catch (_: android.content.ActivityNotFoundException) {
        val ext = file.name.substringAfterLast('.', "").uppercase(Locale.getDefault())
        val label = if (ext.isNotEmpty()) "$ext file" else "this file"
        notifyUser("No compatible app found to open $label")
    } catch (e: Exception) {
        e.printStackTrace()
        notifyUser("Unable to open file externally: ${e.localizedMessage ?: "Unknown error"}")
    }
}
