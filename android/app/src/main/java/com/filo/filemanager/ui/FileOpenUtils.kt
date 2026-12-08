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
private val EXTERNAL_OFFICE_EXTENSIONS = setOf("xlsx", "xls", "pptx", "ppt", "doc", "ods", "odp", "rtf")
val TEXT_VIEWABLE_EXTENSIONS = setOf(
    "txt", "json", "md", "markdown", "csv", "tsv", "xml", "log",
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

    if (ext in EXTERNAL_OFFICE_EXTENSIONS) {
        if (state.query.isNotEmpty()) {
            focusManager.clearFocus()
            onAction(AppAction.SetQuery(""))
        }
        val mime = getMimeTypeForFile(file.name)
        openFileInExternalApp(context, file, mime) { msg -> onAction(AppAction.ShowToast(msg)) }
        return
    }

    if (ext == "pdf" || ext == "docx" || file.type == "image" || ext in TEXT_VIEWABLE_EXTENSIONS) {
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
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(file.path))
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
    return when (ext) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "doc" -> "application/msword"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "xls" -> "application/vnd.ms-excel"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "ppt" -> "application/vnd.ms-powerpoint"
        "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "odp" -> "application/vnd.oasis.opendocument.presentation"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "rtf" -> "application/rtf"
        "csv" -> "text/csv"
        "html", "htm" -> "text/html"
        "xml" -> "text/xml"
        "json" -> "application/json"
        "txt", "log", "md", "markdown", "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "css", "scss", "sh", "bash", "zsh", "properties", "conf", "cfg", "ini", "yaml", "yml", "toml", "sql", "gradle", "env", "gitignore", "bat", "ps1", "c", "cpp", "h", "hpp", "rs", "go", "rb", "php", "swift", "pro", "tsv" -> "text/plain"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/mp4"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        "apk" -> "application/vnd.android.package-archive"
        else -> "*/*"
    }
}

fun openFileInExternalApp(
    context: Context,
    file: FileItem,
    defaultMime: String = "*/*",
    onShowToast: ((String) -> Unit)? = null
) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(file.path))
        val resolvedMime = getMimeTypeForFile(file.name)
        val mimeType = if (resolvedMime != "*/*") resolvedMime else defaultMime
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Open with").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    } catch (e: Exception) {
        e.printStackTrace()
        val ext = file.name.substringAfterLast('.', "").uppercase(Locale.getDefault())
        val msg = "No app found to open $ext file. Please install a compatible viewer."
        if (onShowToast != null) {
            onShowToast(msg)
        } else {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
}
