package com.filo.filemanager.ui

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppAction
import com.filo.filemanager.FileItem
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.orionSpringClick
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.roundToInt

private const val SOFT_LARGE_FILE_BYTES = 512L * 1024L      // 512 KB warning
private const val HARD_PREVIEW_CAP_BYTES = 2L * 1024L * 1024L // 2 MB safe cap
private const val HIGHLIGHT_CHAR_LIMIT = 250_000
private const val MAX_UNDO_HISTORY = 100

private enum class TextEncodingOption(val label: String, val charset: Charset, val bom: ByteArray? = null) {
    UTF_8("UTF-8", StandardCharsets.UTF_8),
    UTF_8_BOM("UTF-8 (BOM)", StandardCharsets.UTF_8, byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())),
    UTF_16("UTF-16", StandardCharsets.UTF_16),
    UTF_16_LE("UTF-16 LE", StandardCharsets.UTF_16LE),
    UTF_16_BE("UTF-16 BE", StandardCharsets.UTF_16BE),
    ISO_8859_1("ISO-8859-1", StandardCharsets.ISO_8859_1),
    US_ASCII("US-ASCII", StandardCharsets.US_ASCII)
}

private data class LoadedTextResult(
    val text: String,
    val totalBytes: Long,
    val detectedEncoding: TextEncodingOption,
    val isTruncated: Boolean,
    val isLikelyBinary: Boolean,
    val error: String? = null
)

private enum class SaveAsDestination(val label: String) {
    SAME_FOLDER("Same folder"),
    DOWNLOADS("Downloads"),
    DOCUMENTS("Documents")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditorViewerScreen(
    fileItem: FileItem,
    onClose: () -> Unit,
    onAction: (AppAction) -> Unit,
    onFileSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var activeFilePath by remember(fileItem.path) { mutableStateOf(fileItem.path) }
    var activeFileName by remember(fileItem.path) { mutableStateOf(fileItem.name) }

    var isLoading by remember(fileItem.path) { mutableStateOf(true) }
    var loadError by remember(fileItem.path) { mutableStateOf<String?>(null) }
    var totalFileBytes by remember(fileItem.path) { mutableLongStateOf(fileItem.sizeBytes) }
    var isOversizedTruncated by remember(fileItem.path) { mutableStateOf(false) }
    var isLikelyBinary by remember(fileItem.path) { mutableStateOf(false) }
    var largeFileBannerDismissed by remember(fileItem.path) { mutableStateOf(false) }
    var binaryWarningDismissed by remember(fileItem.path) { mutableStateOf(false) }

    var isEditMode by remember(fileItem.path) { mutableStateOf(false) }
    var wrapText by remember { mutableStateOf(true) }
    var showLineNumbers by remember { mutableStateOf(true) }
    var fontSizeSp by remember { mutableFloatStateOf(14f) }
    var selectedEncoding by remember(fileItem.path) { mutableStateOf(TextEncodingOption.UTF_8) }

    var savedTextSnapshot by remember(fileItem.path) { mutableStateOf("") }
    var editorValue by remember(fileItem.path) { mutableStateOf(TextFieldValue("")) }
    var undoStack by remember(fileItem.path) { mutableStateOf<List<TextFieldValue>>(emptyList()) }
    var redoStack by remember(fileItem.path) { mutableStateOf<List<TextFieldValue>>(emptyList()) }
    var lastEditTimestamp by remember { mutableLongStateOf(0L) }

    var isSaving by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var closeAfterSave by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showEncodingSheet by remember { mutableStateOf(false) }
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var pendingSaveText by remember { mutableStateOf<String?>(null) }

    // Find bar state
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findCaseSensitive by remember { mutableStateOf(false) }
    var activeMatchIndex by remember { mutableIntStateOf(0) }

    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val isDirty = editorValue.text != savedTextSnapshot
    val isRemoteUnsaveable = remember(activeFilePath) {
        activeFilePath.startsWith("smb_") ||
            activeFilePath.startsWith("ftp_") ||
            activeFilePath.startsWith("sftp_") ||
            activeFilePath.startsWith("webdav_") ||
            activeFilePath.startsWith("nextcloud_") ||
            activeFilePath.startsWith("drive_id:") ||
            activeFilePath.startsWith("mega_id:") ||
            activeFilePath.startsWith("dropbox_id:")
    }

    suspend fun loadContentFromSource(path: String, overrideEncoding: TextEncodingOption? = null) {
        isLoading = true
        loadError = null
        val result = readTextSafely(context, path, overrideEncoding)
        isLoading = false
        totalFileBytes = result.totalBytes
        isOversizedTruncated = result.isTruncated
        isLikelyBinary = result.isLikelyBinary
        selectedEncoding = result.detectedEncoding
        loadError = result.error
        if (result.error == null) {
            savedTextSnapshot = result.text
            editorValue = TextFieldValue(result.text)
            undoStack = emptyList()
            redoStack = emptyList()
            if (result.isTruncated || result.isLikelyBinary) {
                isEditMode = false
            }
        }
    }

    LaunchedEffect(activeFilePath) {
        loadContentFromSource(activeFilePath, null)
    }

    val safCreateDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val contentToWrite = pendingSaveText ?: editorValue.text
        pendingSaveText = null
        if (uri != null) {
            scope.launch {
                isSaving = true
                val err = writeTextToUri(context, uri, contentToWrite, selectedEncoding)
                isSaving = false
                if (err == null) {
                    activeFilePath = uri.toString()
                    activeFileName = resolveDisplayName(context, uri) ?: activeFileName
                    savedTextSnapshot = contentToWrite
                    totalFileBytes = contentToWrite.toByteArray(selectedEncoding.charset).size.toLong()
                    onAction(AppAction.ShowToast("Saved to $activeFileName"))
                    onFileSaved()
                    if (closeAfterSave) {
                        closeAfterSave = false
                        onClose()
                    }
                } else {
                    closeAfterSave = false
                    onAction(AppAction.ShowToast("Save failed: $err"))
                }
            }
        } else {
            closeAfterSave = false
        }
    }

    fun performDirectSave(onComplete: ((Boolean) -> Unit)? = null) {
        if (isSaving) return
        val content = editorValue.text
        if (isRemoteUnsaveable) {
            pendingSaveText = content
            onAction(AppAction.ShowToast("Choose a local or cloud document location to save"))
            safCreateDocumentLauncher.launch(activeFileName)
            return
        }
        scope.launch {
            isSaving = true
            val error = if (activeFilePath.startsWith("content://")) {
                writeTextToUri(context, Uri.parse(activeFilePath), content, selectedEncoding)
            } else {
                writeTextToFile(context, File(activeFilePath), content, selectedEncoding)
            }
            isSaving = false
            if (error == null) {
                savedTextSnapshot = content
                totalFileBytes = content.toByteArray(selectedEncoding.charset).size.toLong()
                onAction(AppAction.ShowToast("Saved $activeFileName"))
                onFileSaved()
                onComplete?.invoke(true)
            } else {
                // Fallback to SAF picker for restricted SD cards / scoped paths
                pendingSaveText = content
                onAction(AppAction.ShowToast("Direct write restricted — choose save destination"))
                safCreateDocumentLauncher.launch(activeFileName)
                onComplete?.invoke(false)
            }
        }
    }

    fun handleAttemptClose() {
        if (isDirty) {
            showUnsavedDialog = true
        } else {
            onClose()
        }
    }

    BackHandler {
        when {
            showUnsavedDialog -> showUnsavedDialog = false
            showSaveAsDialog -> showSaveAsDialog = false
            showEncodingSheet -> showEncodingSheet = false
            showMoreMenu -> showMoreMenu = false
            else -> handleAttemptClose()
        }
    }

    // Find match ranges
    val matchRanges by remember(editorValue.text, findQuery, findCaseSensitive) {
        derivedStateOf {
            if (findQuery.isEmpty()) {
                emptyList()
            } else {
                findMatchRanges(editorValue.text, findQuery, findCaseSensitive)
            }
        }
    }

    LaunchedEffect(matchRanges.size, findQuery) {
        activeMatchIndex = if (matchRanges.isEmpty()) 0 else activeMatchIndex.coerceIn(0, matchRanges.lastIndex)
    }

    fun scrollToMatch(index: Int) {
        val target = matchRanges.getOrNull(index) ?: return
        val layout = textLayoutResult ?: return
        scope.launch {
            try {
                val safeOffset = target.first.coerceIn(0, editorValue.text.length)
                val line = layout.getLineForOffset(safeOffset)
                val yPx = layout.getLineTop(line).roundToInt()
                verticalScroll.animateScrollTo((yPx - 120).coerceAtLeast(0))
            } catch (_: Exception) {}
        }
    }

    fun pushUndoSnapshot(prev: TextFieldValue, next: TextFieldValue) {
        if (prev.text == next.text) return
        val now = System.currentTimeMillis()
        val charDelta = kotlin.math.abs(next.text.length - prev.text.length)
        val shouldCoalesce = (now - lastEditTimestamp) < 450L &&
            charDelta == 1 &&
            !next.text.endsWith(" ") &&
            !next.text.endsWith("\n") &&
            undoStack.isNotEmpty()
        if (!shouldCoalesce) {
            val updated = (undoStack + prev)
            undoStack = if (updated.size > MAX_UNDO_HISTORY) updated.drop(updated.size - MAX_UNDO_HISTORY) else updated
        }
        redoStack = emptyList()
        lastEditTimestamp = now
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        haptics.tap()
        val prev = undoStack.last()
        undoStack = undoStack.dropLast(1)
        redoStack = (redoStack + editorValue).takeLast(MAX_UNDO_HISTORY)
        editorValue = prev
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        haptics.tap()
        val next = redoStack.last()
        redoStack = redoStack.dropLast(1)
        undoStack = (undoStack + editorValue).takeLast(MAX_UNDO_HISTORY)
        editorValue = next
    }

    // Logical line start offsets for line-number gutter
    val lineStarts by remember(editorValue.text) {
        derivedStateOf {
            val starts = ArrayList<Int>(256)
            starts.add(0)
            val txt = editorValue.text
            for (i in txt.indices) {
                if (txt[i] == '\n') {
                    starts.add(i + 1)
                }
            }
            starts
        }
    }

    val highlightColor = ExpressiveTokens.OrionAmber.copy(alpha = 0.34f)
    val activeHighlightColor = ExpressiveTokens.OrionAmber.copy(alpha = 0.78f)
    val highlightTextColor = Color.Black

    val viewAnnotatedText = remember(
        editorValue.text,
        matchRanges,
        activeMatchIndex,
        showFindBar,
        findQuery
    ) {
        if (!showFindBar || matchRanges.isEmpty() || editorValue.text.length > HIGHLIGHT_CHAR_LIMIT) {
            AnnotatedString(editorValue.text)
        } else {
            buildAnnotatedString {
                append(editorValue.text)
                val activeRange = matchRanges.getOrNull(activeMatchIndex)
                for (range in matchRanges) {
                    val isCurrent = range == activeRange
                    addStyle(
                        style = SpanStyle(
                            background = if (isCurrent) activeHighlightColor else highlightColor,
                            color = if (isCurrent) highlightTextColor else colors.text,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                        ),
                        start = range.first,
                        end = (range.last + 1).coerceAtMost(editorValue.text.length)
                    )
                }
            }
        }
    }

    val editVisualTransformation = remember(
        matchRanges,
        activeMatchIndex,
        showFindBar,
        editorValue.text
    ) {
        if (!showFindBar || matchRanges.isEmpty() || editorValue.text.length > HIGHLIGHT_CHAR_LIMIT) {
            VisualTransformation.None
        } else {
            VisualTransformation { text ->
                val annotated = buildAnnotatedString {
                    append(text.text)
                    val activeRange = matchRanges.getOrNull(activeMatchIndex)
                    for (range in matchRanges) {
                        if (range.first < text.length) {
                            val end = (range.last + 1).coerceAtMost(text.length)
                            val isCurrent = range == activeRange
                            addStyle(
                                style = SpanStyle(
                                    background = if (isCurrent) activeHighlightColor else highlightColor,
                                    color = if (isCurrent) highlightTextColor else colors.text
                                ),
                                start = range.first,
                                end = end
                            )
                        }
                    }
                }
                TransformedText(annotated, OffsetMapping.Identity)
            }
        }
    }

    // Unsaved changes prompt
    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            containerColor = colors.container,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Outlined.SaveAs,
                    contentDescription = null,
                    tint = colors.accent
                )
            },
            title = {
                Text(
                    text = "Unsaved changes",
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )
            },
            text = {
                Text(
                    text = "Save changes to \"$activeFileName\" before closing?",
                    fontFamily = LocalAppFont.current,
                    fontSize = 14.sp,
                    color = colors.muted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnsavedDialog = false
                        closeAfterSave = true
                        performDirectSave { success ->
                            if (success) {
                                closeAfterSave = false
                                onClose()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.ink
                    )
                ) {
                    Text("Save", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showUnsavedDialog = false }) {
                        Text("Cancel", fontFamily = LocalAppFont.current, color = colors.muted)
                    }
                    TextButton(
                        onClick = {
                            showUnsavedDialog = false
                            onClose()
                        }
                    ) {
                        Text(
                            "Discard",
                            fontFamily = LocalAppFont.current,
                            color = ExpressiveTokens.OrionRose,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        )
    }

    // Encoding selector sheet
    if (showEncodingSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEncodingSheet = false },
            containerColor = colors.container
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Character Encoding",
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = colors.text,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                TextEncodingOption.entries.forEach { option ->
                    val selected = option == selectedEncoding
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) colors.accent.copy(alpha = 0.14f) else colors.card)
                            .border(
                                1.dp,
                                if (selected) colors.accent else colors.line.copy(alpha = colors.lineAlpha),
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                showEncodingSheet = false
                                if (option != selectedEncoding) {
                                    if (isDirty) {
                                        selectedEncoding = option
                                        onAction(AppAction.ShowToast("Encoding set to ${option.label} for next save"))
                                    } else {
                                        scope.launch {
                                            loadContentFromSource(activeFilePath, option)
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = option.label,
                            fontFamily = LocalAppFont.current,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 14.5.sp,
                            color = if (selected) colors.accent else colors.text
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Save As dialog
    if (showSaveAsDialog) {
        var newFileName by remember(activeFileName) { mutableStateOf(activeFileName) }
        val canSaveSameFolder = !activeFilePath.startsWith("content://") && !isRemoteUnsaveable
        var chosenDest by remember {
            mutableStateOf(if (canSaveSameFolder) SaveAsDestination.SAME_FOLDER else SaveAsDestination.DOCUMENTS)
        }

        AlertDialog(
            onDismissRequest = { showSaveAsDialog = false },
            containerColor = colors.container,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Save As",
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newFileName,
                        onValueChange = { newFileName = it },
                        singleLine = true,
                        label = { Text("File name", fontFamily = LocalAppFont.current) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Destination folder",
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.muted
                    )

                    SaveAsDestination.entries.forEach { dest ->
                        if (dest == SaveAsDestination.SAME_FOLDER && !canSaveSameFolder) return@forEach
                        val selected = dest == chosenDest
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) colors.accent.copy(alpha = 0.14f) else colors.card)
                                .border(
                                    1.dp,
                                    if (selected) colors.accent else colors.line.copy(alpha = colors.lineAlpha),
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { chosenDest = dest }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = { chosenDest = dest })
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = dest.label,
                                fontFamily = LocalAppFont.current,
                                fontSize = 13.5.sp,
                                color = colors.text
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val nameTrim = newFileName.trim().ifEmpty { activeFileName }
                            showSaveAsDialog = false
                            pendingSaveText = editorValue.text
                            safCreateDocumentLauncher.launch(nameTrim)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pick folder / SD card…", fontFamily = LocalAppFont.current)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = newFileName.trim().isNotEmpty() && !isSaving,
                    onClick = {
                        val cleanName = newFileName.trim()
                        val targetDir = when (chosenDest) {
                            SaveAsDestination.SAME_FOLDER -> File(activeFilePath).parentFile
                                ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                            SaveAsDestination.DOWNLOADS -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                            SaveAsDestination.DOCUMENTS -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                        }
                        val targetFile = File(targetDir, cleanName)
                        showSaveAsDialog = false
                        val content = editorValue.text
                        scope.launch {
                            isSaving = true
                            val err = writeTextToFile(context, targetFile, content, selectedEncoding)
                            isSaving = false
                            if (err == null) {
                                activeFilePath = targetFile.absolutePath
                                activeFileName = targetFile.name
                                savedTextSnapshot = content
                                totalFileBytes = content.toByteArray(selectedEncoding.charset).size.toLong()
                                onAction(AppAction.ShowToast("Saved as ${targetFile.name}"))
                                onFileSaved()
                            } else {
                                pendingSaveText = content
                                onAction(AppAction.ShowToast("Cannot write directly — pick destination"))
                                safCreateDocumentLauncher.launch(cleanName)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                ) {
                    Text("Save", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveAsDialog = false }) {
                    Text("Cancel", fontFamily = LocalAppFont.current, color = colors.muted)
                }
            }
        )
    }

    // Main Scaffold
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .orionSpringClick(CircleShape) {
                        haptics.tap()
                        handleAttemptClose()
                    }
                    .background(colors.card, CircleShape)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.text,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = activeFileName,
                        fontFamily = LocalAppFont.current,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isDirty) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = ExpressiveTokens.OrionAmber.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "Edited",
                                fontFamily = LocalAppFont.current,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ExpressiveTokens.OrionAmber,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${selectedEncoding.label} · ${lineStarts.size} lines · ${formatSize(totalFileBytes)}",
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Dark/Light viewer theme toggle
            IconButton(
                onClick = {
                    haptics.tap()
                    onAction(AppAction.ToggleViewerTheme(colors.isDark))
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (colors.isDark) Icons.Filled.DarkMode else Icons.Outlined.DarkMode,
                    contentDescription = if (colors.isDark) "Switch to Light Mode" else "Switch to Dark Mode",
                    tint = if (colors.isDark) colors.accent else colors.text,
                    modifier = Modifier.size(19.dp)
                )
            }

            // Find button
            IconButton(
                onClick = {
                    haptics.tap()
                    showFindBar = !showFindBar
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Find in file",
                    tint = if (showFindBar) colors.accent else colors.text,
                    modifier = Modifier.size(20.dp)
                )
            }

            // View <-> Edit Mode toggle pill
            if (!isLoading && loadError == null && !isOversizedTruncated) {
                Surface(
                    shape = CircleShape,
                    color = if (isEditMode) colors.accent else colors.card,
                    border = BorderStroke(
                        1.dp,
                        if (isEditMode) colors.accent else colors.line.copy(alpha = colors.lineAlpha)
                    ),
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptics.tap()
                            isEditMode = !isEditMode
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isEditMode) Icons.Outlined.Visibility else Icons.Outlined.Edit,
                            contentDescription = if (isEditMode) "Switch to View Mode" else "Edit file",
                            tint = if (isEditMode) colors.ink else colors.text,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isEditMode) "View" else "Edit",
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isEditMode) colors.ink else colors.text
                        )
                    }
                }
            }

            // Save button when dirty
            if (isDirty) {
                IconButton(
                    enabled = !isSaving,
                    onClick = {
                        haptics.tap()
                        performDirectSave()
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = colors.accent)
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Save,
                            contentDescription = "Save",
                            tint = colors.accent,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // Overflow Menu
            Box {
                IconButton(
                    onClick = {
                        haptics.tap()
                        showMoreMenu = true
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More options",
                        tint = colors.text,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false },
                    containerColor = colors.container,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    if (!isOversizedTruncated && loadError == null) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.Save, null, tint = colors.text) },
                            text = { Text("Save", fontFamily = LocalAppFont.current, color = colors.text) },
                            enabled = isDirty && !isSaving,
                            onClick = {
                                showMoreMenu = false
                                performDirectSave()
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.SaveAs, null, tint = colors.text) },
                            text = { Text("Save As…", fontFamily = LocalAppFont.current, color = colors.text) },
                            onClick = {
                                showMoreMenu = false
                                showSaveAsDialog = true
                            }
                        )
                    }
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.WrapText, null, tint = colors.text) },
                        text = {
                            Text(
                                if (wrapText) "Word wrap: On" else "Word wrap: Off",
                                fontFamily = LocalAppFont.current,
                                color = colors.text
                            )
                        },
                        onClick = {
                            showMoreMenu = false
                            wrapText = !wrapText
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.FormatListNumbered, null, tint = colors.text) },
                        text = {
                            Text(
                                if (showLineNumbers) "Line numbers: On" else "Line numbers: Off",
                                fontFamily = LocalAppFont.current,
                                color = colors.text
                            )
                        },
                        onClick = {
                            showMoreMenu = false
                            showLineNumbers = !showLineNumbers
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.Translate, null, tint = colors.text) },
                        text = {
                            Text(
                                "Encoding (${selectedEncoding.label})",
                                fontFamily = LocalAppFont.current,
                                color = colors.text
                            )
                        },
                        onClick = {
                            showMoreMenu = false
                            showEncodingSheet = true
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.FormatSize, null, tint = colors.text) },
                        text = { Text("Font size: ${fontSizeSp.toInt()}sp", fontFamily = LocalAppFont.current, color = colors.text) },
                        trailingIcon = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = { fontSizeSp = (fontSizeSp - 1f).coerceAtLeast(10f) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Remove, "Smaller", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { fontSizeSp = (fontSizeSp + 1f).coerceAtMost(24f) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Add, "Larger", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        onClick = {}
                    )
                    if (!activeFilePath.startsWith("content://") && !isRemoteUnsaveable) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = colors.text) },
                            text = { Text("Open with external app", fontFamily = LocalAppFont.current, color = colors.text) },
                            onClick = {
                                showMoreMenu = false
                                openFileInExternalApp(context, fileItem.copy(path = activeFilePath, name = activeFileName), getMimeTypeForFile(activeFileName))
                            }
                        )
                    }
                }
            }
        }

        // Find-in-File Bar
        AnimatedVisibility(
            visible = showFindBar,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                color = colors.container,
                border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.Search, null, tint = colors.muted, modifier = Modifier.size(18.dp))
                    BasicTextField(
                        value = findQuery,
                        onValueChange = { findQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = LocalAppFont.current,
                            fontSize = 14.sp,
                            color = colors.text
                        ),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (matchRanges.isNotEmpty()) {
                                    activeMatchIndex = (activeMatchIndex + 1) % matchRanges.size
                                    scrollToMatch(activeMatchIndex)
                                }
                            }
                        ),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (findQuery.isEmpty()) {
                                    Text(
                                        "Find in file…",
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 14.sp,
                                        color = colors.muted
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )

                    if (findQuery.isNotEmpty()) {
                        Text(
                            text = if (matchRanges.isEmpty()) "0/0" else "${activeMatchIndex + 1}/${matchRanges.size}",
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.5.sp,
                            color = if (matchRanges.isEmpty()) ExpressiveTokens.OrionRose else colors.muted
                        )
                    }

                    // Case-sensitivity toggle
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (findCaseSensitive) colors.accent.copy(alpha = 0.2f) else Color.Transparent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { findCaseSensitive = !findCaseSensitive }
                    ) {
                        Text(
                            text = "Aa",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (findCaseSensitive) colors.accent else colors.muted,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }

                    IconButton(
                        enabled = matchRanges.isNotEmpty(),
                        onClick = {
                            if (matchRanges.isNotEmpty()) {
                                activeMatchIndex = if (activeMatchIndex - 1 < 0) matchRanges.lastIndex else activeMatchIndex - 1
                                scrollToMatch(activeMatchIndex)
                            }
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.KeyboardArrowUp, "Previous match", modifier = Modifier.size(18.dp))
                    }

                    IconButton(
                        enabled = matchRanges.isNotEmpty(),
                        onClick = {
                            if (matchRanges.isNotEmpty()) {
                                activeMatchIndex = (activeMatchIndex + 1) % matchRanges.size
                                scrollToMatch(activeMatchIndex)
                            }
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, "Next match", modifier = Modifier.size(18.dp))
                    }

                    IconButton(
                        onClick = {
                            showFindBar = false
                            findQuery = ""
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Close, "Close find", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Large-file / Oversized / Binary safety banners
        if (isOversizedTruncated) {
            SafetyWarningBanner(
                icon = Icons.Outlined.WarningAmber,
                tint = ExpressiveTokens.OrionAmber,
                message = "Large file (${formatSize(totalFileBytes)}). Showing first 2 MB in read-only mode to keep the UI smooth.",
                onDismiss = null
            )
        } else if (totalFileBytes >= SOFT_LARGE_FILE_BYTES && !largeFileBannerDismissed) {
            SafetyWarningBanner(
                icon = Icons.Outlined.Info,
                tint = ExpressiveTokens.OrionBlue,
                message = "Large file (${formatSize(totalFileBytes)}). Disabling word wrap may improve scrolling speed.",
                onDismiss = { largeFileBannerDismissed = true }
            )
        }

        if (isLikelyBinary && !binaryWarningDismissed) {
            SafetyWarningBanner(
                icon = Icons.Outlined.CodeOff,
                tint = ExpressiveTokens.OrionRose,
                message = "This file appears to contain binary data. Viewing as ${selectedEncoding.label}.",
                onDismiss = { binaryWarningDismissed = true }
            )
        }

        // Content Area
        var contentViewportHeightPx by remember { mutableIntStateOf(0) }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .onSizeChanged { contentViewportHeightPx = it.height }
                .clip(RoundedCornerShape(18.dp))
                .background(colors.card)
                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(18.dp))
        ) {
            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }
                loadError != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = ExpressiveTokens.OrionRose,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = loadError ?: "Unable to read file",
                            fontFamily = LocalAppFont.current,
                            fontSize = 14.sp,
                            color = colors.text
                        )
                    }
                }
                else -> {
                    val codeTextStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.45f).sp,
                        color = colors.text
                    )
                    val lineNumberColor = colors.muted.copy(alpha = 0.6f)
                    val dividerColor = colors.line.copy(alpha = colors.lineAlpha)
                    val textMeasurer = rememberTextMeasurer()

                    val digits = lineStarts.size.toString().length.coerceAtLeast(2)
                    val gutterWidth = (digits * 9 + 14).coerceAtLeast(34).dp

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(verticalScroll)
                    ) {
                        if (showLineNumbers) {
                            val gutterNumberStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = (fontSizeSp - 2f).coerceAtLeast(10f).sp,
                                color = lineNumberColor
                            )
                            Canvas(
                                modifier = Modifier
                                    .width(gutterWidth)
                                    .fillMaxHeight()
                                    .defaultMinSize(
                                        minHeight = with(density) {
                                            (textLayoutResult?.size?.height ?: 0).toDp()
                                        }
                                    )
                                    .padding(top = 12.dp, bottom = 12.dp)
                            ) {
                                val layout = textLayoutResult
                                drawLine(
                                    color = dividerColor,
                                    start = Offset(size.width - 1f, 0f),
                                    end = Offset(size.width - 1f, size.height),
                                    strokeWidth = 1.dp.toPx()
                                )
                                if (layout != null && editorValue.text.isNotEmpty() && layout.lineCount > 0) {
                                    val layoutTextLen = layout.layoutInput.text.length
                                    val viewTop = (verticalScroll.value - 80).coerceAtLeast(0).toFloat()
                                    val viewBottom = if (contentViewportHeightPx > 0) {
                                        (verticalScroll.value + contentViewportHeightPx + 80).toFloat()
                                    } else {
                                        size.height
                                    }
                                    val firstVisLine = layout.getLineForVerticalPosition(viewTop).coerceIn(0, layout.lineCount - 1)
                                    val lastVisLine = layout.getLineForVerticalPosition(viewBottom).coerceIn(firstVisLine, layout.lineCount - 1)
                                    val minOffset = layout.getLineStart(firstVisLine)
                                    val maxOffset = layout.getLineEnd(lastVisLine)

                                    val bsStart = lineStarts.binarySearch(minOffset)
                                    val startLineIdx = if (bsStart >= 0) bsStart else (-bsStart - 2).coerceAtLeast(0)
                                    val bsEnd = lineStarts.binarySearch(maxOffset)
                                    val endLineIdx = if (bsEnd >= 0) bsEnd else (-bsEnd - 2).coerceIn(startLineIdx, lineStarts.lastIndex)

                                    for (idx in startLineIdx..endLineIdx) {
                                        val startOffset = lineStarts[idx].coerceAtMost(layoutTextLen)
                                        val visualLine = layout.getLineForOffset(startOffset)
                                        val y = layout.getLineTop(visualLine)
                                        val label = (idx + 1).toString()
                                        val measured = textMeasurer.measure(label, gutterNumberStyle)
                                        val x = (size.width - measured.size.width - 6.dp.toPx()).coerceAtLeast(2.dp.toPx())
                                        drawText(
                                            textLayoutResult = measured,
                                            topLeft = Offset(x, y + 2.dp.toPx())
                                        )
                                    }
                                } else {
                                    val measured = textMeasurer.measure("1", gutterNumberStyle)
                                    val x = (size.width - measured.size.width - 6.dp.toPx()).coerceAtLeast(2.dp.toPx())
                                    drawText(textLayoutResult = measured, topLeft = Offset(x, 2.dp.toPx()))
                                }
                            }
                        }

                        val hScrollMod = if (wrapText) {
                            Modifier.weight(1f)
                        } else {
                            Modifier
                                .weight(1f)
                                .horizontalScroll(horizontalScroll)
                        }

                        Box(
                            modifier = hScrollMod.padding(12.dp)
                        ) {
                            if (isEditMode) {
                                BasicTextField(
                                    value = editorValue,
                                    onValueChange = { updated ->
                                        pushUndoSnapshot(editorValue, updated)
                                        editorValue = updated
                                    },
                                    textStyle = codeTextStyle,
                                    cursorBrush = SolidColor(colors.accent),
                                    visualTransformation = editVisualTransformation,
                                    onTextLayout = { textLayoutResult = it },
                                    decorationBox = { innerTextField ->
                                        if (editorValue.text.isEmpty()) {
                                            Text(
                                                text = "Empty file — tap to type…",
                                                style = codeTextStyle.copy(color = colors.muted)
                                            )
                                        }
                                        innerTextField()
                                    },
                                    modifier = if (wrapText) Modifier.fillMaxWidth() else Modifier.widthIn(min = 240.dp)
                                )
                            } else {
                                SelectionContainer {
                                    Text(
                                        text = if (editorValue.text.isEmpty()) AnnotatedString("(Empty file)") else viewAnnotatedText,
                                        style = if (editorValue.text.isEmpty()) codeTextStyle.copy(color = colors.muted) else codeTextStyle,
                                        softWrap = wrapText,
                                        onTextLayout = { textLayoutResult = it },
                                        modifier = if (wrapText) Modifier.fillMaxWidth() else Modifier.widthIn(min = 240.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Editor Toolbar (visible in Edit Mode)
        AnimatedVisibility(visible = isEditMode && !isLoading && loadError == null) {
            Surface(
                color = colors.container,
                border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha)),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            enabled = undoStack.isNotEmpty(),
                            onClick = { performUndo() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Undo",
                                tint = if (undoStack.isNotEmpty()) colors.text else colors.muted.copy(alpha = 0.4f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            enabled = redoStack.isNotEmpty(),
                            onClick = { performRedo() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Redo,
                                contentDescription = "Redo",
                                tint = if (redoStack.isNotEmpty()) colors.text else colors.muted.copy(alpha = 0.4f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                haptics.tap()
                                wrapText = !wrapText
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.WrapText,
                                contentDescription = "Toggle Word Wrap",
                                tint = if (wrapText) colors.accent else colors.muted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                haptics.tap()
                                showLineNumbers = !showLineNumbers
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FormatListNumbered,
                                contentDescription = "Toggle Line Numbers",
                                tint = if (showLineNumbers) colors.accent else colors.muted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                haptics.tap()
                                showSaveAsDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Save As", fontFamily = LocalAppFont.current, fontSize = 13.sp, color = colors.text)
                        }
                        Button(
                            enabled = isDirty && !isSaving,
                            onClick = {
                                haptics.tap()
                                performDirectSave()
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.ink
                            )
                        ) {
                            Text(
                                text = if (isSaving) "Saving…" else "Save",
                                fontFamily = LocalAppFont.current,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SafetyWarningBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    message: String,
    onDismiss: (() -> Unit)?
) {
    val colors = ExpressiveTheme.colors
    Surface(
        color = tint.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .padding(bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(
                text = message,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.text,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, "Dismiss", tint = colors.muted, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

private fun findMatchRanges(text: String, query: String, caseSensitive: Boolean): List<IntRange> {
    if (query.isEmpty() || text.isEmpty()) return emptyList()
    val ranges = ArrayList<IntRange>()
    var index = 0
    while (index <= text.length - query.length) {
        val found = text.indexOf(query, startIndex = index, ignoreCase = !caseSensitive)
        if (found == -1) break
        ranges.add(found until (found + query.length))
        index = found + query.length.coerceAtLeast(1)
        if (ranges.size >= 5000) break
    }
    return ranges
}

private suspend fun readTextSafely(
    context: Context,
    path: String,
    overrideEncoding: TextEncodingOption?
): LoadedTextResult = withContext(Dispatchers.IO) {
    try {
        var totalSize = 0L
        val rawBytes: ByteArray = if (path.startsWith("content://")) {
            val uri = Uri.parse(path)
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length >= 0) totalSize = afd.length
            }
            context.contentResolver.openInputStream(uri)?.use { input ->
                readUpToCap(input, HARD_PREVIEW_CAP_BYTES.toInt() + 1)
            } ?: return@withContext LoadedTextResult("", 0L, TextEncodingOption.UTF_8, false, false, "Could not open file stream.")
        } else {
            val file = File(path)
            if (!file.exists()) {
                return@withContext LoadedTextResult("", 0L, TextEncodingOption.UTF_8, false, false, "File not found: $path")
            }
            totalSize = file.length()
            file.inputStream().use { input ->
                readUpToCap(input, HARD_PREVIEW_CAP_BYTES.toInt() + 1)
            }
        }

        if (totalSize <= 0L) totalSize = rawBytes.size.toLong()
        val isTruncated = rawBytes.size > HARD_PREVIEW_CAP_BYTES || totalSize > HARD_PREVIEW_CAP_BYTES
        val usableBytes = if (rawBytes.size > HARD_PREVIEW_CAP_BYTES.toInt()) {
            rawBytes.copyOf(HARD_PREVIEW_CAP_BYTES.toInt())
        } else {
            rawBytes
        }

        val (detectedEncoding, bomOffset) = if (overrideEncoding != null) {
            overrideEncoding to 0
        } else {
            detectEncodingAndBom(usableBytes)
        }

        val isBinary = if (detectedEncoding == TextEncodingOption.UTF_16 ||
            detectedEncoding == TextEncodingOption.UTF_16_LE ||
            detectedEncoding == TextEncodingOption.UTF_16_BE
        ) {
            false
        } else {
            sniffBinary(usableBytes, bomOffset)
        }

        val decoded = String(usableBytes, bomOffset, usableBytes.size - bomOffset, detectedEncoding.charset)
            .replace("\r\n", "\n")

        LoadedTextResult(
            text = decoded,
            totalBytes = totalSize,
            detectedEncoding = detectedEncoding,
            isTruncated = isTruncated,
            isLikelyBinary = isBinary,
            error = null
        )
    } catch (e: Exception) {
        LoadedTextResult(
            text = "",
            totalBytes = 0L,
            detectedEncoding = overrideEncoding ?: TextEncodingOption.UTF_8,
            isTruncated = false,
            isLikelyBinary = false,
            error = e.localizedMessage ?: "Failed to read file"
        )
    }
}

private fun readUpToCap(input: InputStream, maxBytes: Int): ByteArray {
    val buffer = ByteArray(16 * 1024)
    val out = java.io.ByteArrayOutputStream()
    var remaining = maxBytes
    while (remaining > 0) {
        val read = input.read(buffer, 0, minOf(buffer.size, remaining))
        if (read <= 0) break
        out.write(buffer, 0, read)
        remaining -= read
    }
    return out.toByteArray()
}

private fun detectEncodingAndBom(bytes: ByteArray): Pair<TextEncodingOption, Int> {
    if (bytes.size >= 3 &&
        bytes[0] == 0xEF.toByte() &&
        bytes[1] == 0xBB.toByte() &&
        bytes[2] == 0xBF.toByte()
    ) {
        return TextEncodingOption.UTF_8_BOM to 3
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
        return TextEncodingOption.UTF_16_BE to 2
    }
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
        return TextEncodingOption.UTF_16_LE to 2
    }
    return TextEncodingOption.UTF_8 to 0
}

private fun sniffBinary(bytes: ByteArray, startOffset: Int): Boolean {
    val sampleEnd = minOf(bytes.size, startOffset + 4096)
    var suspicious = 0
    val sampleLen = (sampleEnd - startOffset).coerceAtLeast(1)
    for (i in startOffset until sampleEnd) {
        val b = bytes[i].toInt() and 0xFF
        if (b == 0) return true
        if (b < 0x09 || (b in 0x0E..0x1F && b != 0x1B)) {
            suspicious++
        }
    }
    return suspicious > sampleLen * 0.12
}

private suspend fun writeTextToFile(
    context: Context,
    file: File,
    content: String,
    encoding: TextEncodingOption
): String? = withContext(Dispatchers.IO) {
    try {
        file.parentFile?.mkdirs()
        file.outputStream().use { out ->
            encoding.bom?.let { out.write(it) }
            out.write(content.toByteArray(encoding.charset))
            out.flush()
        }
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
        null
    } catch (e: Exception) {
        e.localizedMessage ?: "Write error"
    }
}

private suspend fun writeTextToUri(
    context: Context,
    uri: Uri,
    content: String,
    encoding: TextEncodingOption
): String? = withContext(Dispatchers.IO) {
    try {
        val outStream = try {
            context.contentResolver.openOutputStream(uri, "wt")
        } catch (_: Exception) {
            context.contentResolver.openOutputStream(uri, "w")
        } ?: return@withContext "Unable to open output stream"
        outStream.use { out ->
            encoding.bom?.let { out.write(it) }
            out.write(content.toByteArray(encoding.charset))
            out.flush()
        }
        null
    } catch (e: Exception) {
        e.localizedMessage ?: "Write error"
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) {
        uri.lastPathSegment?.substringAfterLast('/')
    }
}
