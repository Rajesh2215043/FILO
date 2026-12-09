package com.filo.filemanager.ui

import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.FileItem
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.OrionTonalIcon
import com.filo.filemanager.ui.expressive.orionSegmentedShape
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

private enum class PdfExportTab(val label: String) {
    IMAGES("Images"),
    TEXT("Text (.txt)")
}

private enum class PdfPageRangeMode(val label: String) {
    CURRENT("Current page"),
    ALL("All pages"),
    CUSTOM("Custom range")
}

private enum class ImageExportTab(val label: String) {
    IMAGE_FORMAT("PNG / JPEG"),
    PDF("Export PDF"),
    TEXT_FALLBACK("Text (.txt)")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfExportBottomSheet(
    fileItem: FileItem,
    externalRenderer: NativePdfRenderer? = null,
    currentPage: Int? = null,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var ownedRenderer by remember { mutableStateOf<NativePdfRenderer?>(null) }
    var passwordPromptVisible by remember { mutableStateOf(false) }
    var unlockPassword by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf<String?>(null) }
    var rendererReadyVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(fileItem.path, externalRenderer) {
        if (externalRenderer == null) {
            val r = NativePdfRenderer(context, File(fileItem.path))
            ownedRenderer = r
            passwordPromptVisible = r.isPasswordProtected
            rendererReadyVersion++
            onDispose {
                r.close()
                ownedRenderer = null
            }
        } else {
            onDispose {}
        }
    }

    val activeRenderer = externalRenderer ?: ownedRenderer
    val pageCount = remember(activeRenderer, rendererReadyVersion) {
        activeRenderer?.pageCount ?: 0
    }

    var selectedTab by remember { mutableStateOf(PdfExportTab.IMAGES) }
    var rangeMode by remember(currentPage) {
        mutableStateOf(if (currentPage != null) PdfPageRangeMode.CURRENT else PdfPageRangeMode.ALL)
    }
    var customRangeText by remember { mutableStateOf("1") }
    var imageFormat by remember { mutableStateOf(ExportImageFormat.JPEG) }
    var jpegQuality by remember { mutableFloatStateOf(90f) }

    var isExporting by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var statusInfo by remember { mutableStateOf<String?>(null) }

    var showFolderPicker by remember { mutableStateOf(false) }
    var pendingDestinationAction by remember { mutableStateOf<((ExportDestination) -> Unit)?>(null) }

    fun resolveSelectedPages(): Result<List<Int>> {
        if (pageCount <= 0) return Result.failure(IllegalStateException("PDF has no readable pages."))
        return when (rangeMode) {
            PdfPageRangeMode.CURRENT -> {
                val p = (currentPage ?: 0).coerceIn(0, pageCount - 1)
                Result.success(listOf(p))
            }
            PdfPageRangeMode.ALL -> Result.success((0 until pageCount).toList())
            PdfPageRangeMode.CUSTOM -> ExportUtils.parsePageRange(customRangeText, pageCount)
        }
    }

    fun runExport(destination: ExportDestination) {
        val renderer = activeRenderer
        if (renderer == null || renderer.pageCount <= 0) {
            statusError = "Unlock or wait for PDF to load before exporting."
            return
        }
        val pagesRes = resolveSelectedPages()
        if (pagesRes.isFailure) {
            statusError = pagesRes.exceptionOrNull()?.message ?: "Invalid page selection."
            return
        }
        val pages = pagesRes.getOrThrow()
        statusError = null
        statusInfo = null
        isExporting = true
        progressCurrent = 0
        progressTotal = pages.size

        scope.launch {
            when (selectedTab) {
                PdfExportTab.IMAGES -> {
                    val res = ExportUtils.exportPdfAsImages(
                        context = context,
                        renderer = renderer,
                        sourceName = fileItem.name,
                        pageIndices = pages,
                        format = imageFormat,
                        jpegQuality = jpegQuality.roundToInt(),
                        destination = destination,
                        onProgress = { cur, tot ->
                            progressCurrent = cur
                            progressTotal = tot
                        }
                    )
                    isExporting = false
                    res.onSuccess { batch ->
                        if (destination is ExportDestination.ShareOnly) {
                            ExportUtils.launchShareIntent(
                                context = context,
                                uris = batch.shareUris,
                                mimeType = imageFormat.mimeType,
                                chooserTitle = "Share exported ${imageFormat.label}"
                            )
                        }
                        onFeedback(batch.message)
                        onDismiss()
                    }.onFailure { err ->
                        statusError = err.localizedMessage ?: "Export failed."
                    }
                }
                PdfExportTab.TEXT -> {
                    when (val outcome = ExportUtils.exportPdfAsText(
                        context = context,
                        renderer = renderer,
                        sourceName = fileItem.name,
                        pageIndices = pages,
                        destination = destination
                    )) {
                        is PdfTextExportOutcome.Success -> {
                            isExporting = false
                            if (destination is ExportDestination.ShareOnly) {
                                ExportUtils.launchShareIntent(
                                    context = context,
                                    uris = outcome.result.shareUris,
                                    mimeType = "text/plain",
                                    chooserTitle = "Share extracted text"
                                )
                            }
                            onFeedback(outcome.result.message)
                            onDismiss()
                        }
                        PdfTextExportOutcome.NoTextLayerDetected -> {
                            isExporting = false
                            statusError = "No embedded text layer detected in the selected page(s). Scanned or image-only PDFs cannot be exported as text."
                        }
                        is PdfTextExportOutcome.Error -> {
                            isExporting = false
                            statusError = outcome.message
                        }
                    }
                }
            }
        }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            runExport(ExportDestination.SafTree(treeUri))
        }
    }

    if (showFolderPicker) {
        val initialDir = File(fileItem.path).parentFile?.takeIf { it.exists() && it.canRead() }?.absolutePath
            ?: Environment.getExternalStorageDirectory().absolutePath
        FolderPickerDialog(
            initialPath = initialDir,
            onDismiss = {
                showFolderPicker = false
                pendingDestinationAction = null
            },
            onFolderSelected = { chosenPath ->
                showFolderPicker = false
                val act = pendingDestinationAction
                pendingDestinationAction = null
                act?.invoke(ExportDestination.LocalFolder(chosenPath))
            },
            confirmLabel = "Save here"
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isExporting) onDismiss() },
        dragHandle = null,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Handle & Header
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.muted.copy(alpha = 0.35f))
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = Icons.Outlined.IosShare,
                    accent = ExpressiveTokens.OrionBlue,
                    size = 44.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Export / Save As",
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    Text(
                        text = "${fileItem.name}${if (pageCount > 0) " · $pageCount pages" else ""}",
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { if (!isExporting) onDismiss() }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.text)
                }
            }

            if (passwordPromptVisible && ownedRenderer != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.card)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "This PDF is password protected. Enter the password to export:",
                        fontFamily = LocalAppFont.current,
                        fontSize = 13.sp,
                        color = colors.text
                    )
                    OutlinedTextField(
                        value = unlockPassword,
                        onValueChange = {
                            unlockPassword = it
                            unlockError = null
                        },
                        label = { Text("PDF Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (unlockError != null) {
                        Text(
                            text = unlockError!!,
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val r = ownedRenderer ?: return@launch
                                val res = r.unlockWithPassword(unlockPassword)
                                if (res.isSuccess) {
                                    passwordPromptVisible = false
                                    rendererReadyVersion++
                                } else {
                                    unlockError = "Incorrect password."
                                }
                            }
                        },
                        enabled = unlockPassword.isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Unlock PDF", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                // Export Type Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PdfExportTab.entries.forEach { tab ->
                        val isSelected = selectedTab == tab
                        ExportChoiceChip(
                            label = tab.label,
                            icon = if (tab == PdfExportTab.IMAGES) Icons.Outlined.Image else Icons.Outlined.TextSnippet,
                            selected = isSelected,
                            onClick = {
                                haptics.tap()
                                selectedTab = tab
                                statusError = null
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Page Selection
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "PAGES TO EXPORT",
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = colors.muted
                    )
                    val availableRanges = buildList {
                        if (currentPage != null) add(PdfPageRangeMode.CURRENT)
                        add(PdfPageRangeMode.ALL)
                        add(PdfPageRangeMode.CUSTOM)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableRanges.forEach { mode ->
                            val isSelected = rangeMode == mode
                            val label = when (mode) {
                                PdfPageRangeMode.CURRENT -> "Page ${(currentPage ?: 0) + 1}"
                                PdfPageRangeMode.ALL -> "All ($pageCount)"
                                PdfPageRangeMode.CUSTOM -> "Custom"
                            }
                            ExportChoiceChip(
                                label = label,
                                icon = null,
                                selected = isSelected,
                                onClick = {
                                    haptics.tap()
                                    rangeMode = mode
                                    statusError = null
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (rangeMode == PdfPageRangeMode.CUSTOM) {
                        OutlinedTextField(
                            value = customRangeText,
                            onValueChange = {
                                customRangeText = it
                                statusError = null
                            },
                            label = { Text("Page range (e.g. 1-3, 5)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Format & Quality (for Image export)
                if (selectedTab == PdfExportTab.IMAGES) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "FORMAT & QUALITY",
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            color = colors.muted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExportImageFormat.entries.forEach { fmt ->
                                ExportChoiceChip(
                                    label = if (fmt == ExportImageFormat.PNG) "PNG (Lossless)" else "JPEG",
                                    icon = null,
                                    selected = imageFormat == fmt,
                                    onClick = {
                                        haptics.tap()
                                        imageFormat = fmt
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (imageFormat == ExportImageFormat.JPEG) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.card)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "JPEG Quality",
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.text
                                    )
                                    Text(
                                        text = "${jpegQuality.roundToInt()}%",
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.accent
                                    )
                                }
                                Slider(
                                    value = jpegQuality,
                                    onValueChange = { jpegQuality = it },
                                    valueRange = 50f..100f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = colors.accent,
                                        activeTrackColor = colors.accent
                                    )
                                )
                            }
                        }
                    }
                }

                if (isExporting) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.card)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (progressTotal > 1) {
                                "Exporting $progressCurrent of $progressTotal..."
                            } else {
                                "Exporting..."
                            },
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text
                        )
                        if (progressTotal > 1) {
                            LinearProgressIndicator(
                                progress = { (progressCurrent.toFloat() / progressTotal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                color = colors.accent,
                                trackColor = colors.line.copy(alpha = 0.25f),
                                modifier = Modifier.fillMaxWidth().clip(CircleShape)
                            )
                        } else {
                            LinearProgressIndicator(
                                color = colors.accent,
                                trackColor = colors.line.copy(alpha = 0.25f),
                                modifier = Modifier.fillMaxWidth().clip(CircleShape)
                            )
                        }
                    }
                }

                if (statusError != null) {
                    Text(
                        text = statusError!!,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f))
                            .padding(12.dp)
                    )
                }

                if (statusInfo != null) {
                    Text(
                        text = statusInfo!!,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        color = colors.accent
                    )
                }

                // Destination Actions
                ExportDestinationButtons(
                    enabled = !isExporting && pageCount > 0,
                    onChooseFiloFolder = {
                        pendingDestinationAction = { dest -> runExport(dest) }
                        showFolderPicker = true
                    },
                    onChooseSafFolder = {
                        safTreeLauncher.launch(null)
                    },
                    onShareDirect = {
                        runExport(ExportDestination.ShareOnly)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageExportBottomSheet(
    files: List<FileItem>,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isBatch = files.size > 1
    var selectedTab by remember(isBatch) {
        mutableStateOf(if (isBatch) ImageExportTab.PDF else ImageExportTab.IMAGE_FORMAT)
    }
    var imageFormat by remember { mutableStateOf(ExportImageFormat.JPEG) }
    var jpegQuality by remember { mutableFloatStateOf(90f) }
    var preserveExif by remember { mutableStateOf(true) }
    var pageSizeOption by remember { mutableStateOf(PdfPageSizeOption.FIT_IMAGE) }

    var isExporting by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var statusError by remember { mutableStateOf<String?>(null) }

    var showFolderPicker by remember { mutableStateOf(false) }
    var pendingDestinationAction by remember { mutableStateOf<((ExportDestination) -> Unit)?>(null) }

    fun runExport(destination: ExportDestination) {
        if (files.isEmpty()) return
        statusError = null
        isExporting = true
        progressCurrent = 0
        progressTotal = files.size

        scope.launch {
            when (selectedTab) {
                ImageExportTab.IMAGE_FORMAT -> {
                    val res = ExportUtils.exportImageConverted(
                        context = context,
                        fileItem = files.first(),
                        format = imageFormat,
                        jpegQuality = jpegQuality.roundToInt(),
                        preserveExif = preserveExif,
                        destination = destination
                    )
                    isExporting = false
                    res.onSuccess { batch ->
                        if (destination is ExportDestination.ShareOnly) {
                            ExportUtils.launchShareIntent(
                                context = context,
                                uris = batch.shareUris,
                                mimeType = imageFormat.mimeType,
                                chooserTitle = "Share ${imageFormat.label}"
                            )
                        }
                        onFeedback(batch.message)
                        onDismiss()
                    }.onFailure { err ->
                        statusError = err.localizedMessage ?: "Failed to export image."
                    }
                }
                ImageExportTab.PDF -> {
                    val res = ExportUtils.exportImagesToPdf(
                        context = context,
                        files = files,
                        pageSizeOption = pageSizeOption,
                        destination = destination,
                        onProgress = { cur, tot ->
                            progressCurrent = cur
                            progressTotal = tot
                        }
                    )
                    isExporting = false
                    res.onSuccess { batch ->
                        if (destination is ExportDestination.ShareOnly) {
                            ExportUtils.launchShareIntent(
                                context = context,
                                uris = batch.shareUris,
                                mimeType = "application/pdf",
                                chooserTitle = "Share PDF"
                            )
                        }
                        onFeedback(batch.message)
                        onDismiss()
                    }.onFailure { err ->
                        statusError = err.localizedMessage ?: "Failed to create PDF."
                    }
                }
                ImageExportTab.TEXT_FALLBACK -> {
                    val first = files.first()
                    val metadataText = ExportUtils.buildImageMetadataText(first)
                    val baseName = first.name.substringBeforeLast('.').ifBlank { "image" }
                    val res = ExportUtils.exportPlainTextSnippet(
                        context = context,
                        text = metadataText,
                        suggestedFileName = "${baseName}_metadata.txt",
                        destination = destination
                    )
                    isExporting = false
                    res.onSuccess { batch ->
                        if (destination is ExportDestination.ShareOnly) {
                            ExportUtils.launchShareIntent(
                                context = context,
                                uris = batch.shareUris,
                                mimeType = "text/plain",
                                chooserTitle = "Share Image Metadata"
                            )
                        }
                        onFeedback(batch.message)
                        onDismiss()
                    }.onFailure { err ->
                        statusError = err.localizedMessage ?: "Failed to export metadata."
                    }
                }
            }
        }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            runExport(ExportDestination.SafTree(treeUri))
        }
    }

    if (showFolderPicker) {
        val initialDir = files.firstOrNull()?.path?.let { File(it).parentFile }
            ?.takeIf { it.exists() && it.canRead() }?.absolutePath
            ?: Environment.getExternalStorageDirectory().absolutePath
        FolderPickerDialog(
            initialPath = initialDir,
            onDismiss = {
                showFolderPicker = false
                pendingDestinationAction = null
            },
            onFolderSelected = { chosenPath ->
                showFolderPicker = false
                val act = pendingDestinationAction
                pendingDestinationAction = null
                act?.invoke(ExportDestination.LocalFolder(chosenPath))
            },
            confirmLabel = "Save here"
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isExporting) onDismiss() },
        dragHandle = null,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.muted.copy(alpha = 0.35f))
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = Icons.Outlined.IosShare,
                    accent = ExpressiveTokens.OrionTeal,
                    size = 44.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBatch) "Export ${files.size} Images as PDF" else "Export / Save As",
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    Text(
                        text = if (isBatch) {
                            files.joinToString(", ") { it.name }
                        } else {
                            files.firstOrNull()?.name ?: ""
                        },
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { if (!isExporting) onDismiss() }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.text)
                }
            }

            if (!isBatch) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ImageExportTab.entries.forEach { tab ->
                        ExportChoiceChip(
                            label = tab.label,
                            icon = null,
                            selected = selectedTab == tab,
                            onClick = {
                                haptics.tap()
                                selectedTab = tab
                                statusError = null
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            when (selectedTab) {
                ImageExportTab.IMAGE_FORMAT -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExportImageFormat.entries.forEach { fmt ->
                            ExportChoiceChip(
                                label = if (fmt == ExportImageFormat.PNG) "PNG (Lossless)" else "JPEG",
                                icon = null,
                                selected = imageFormat == fmt,
                                onClick = {
                                    haptics.tap()
                                    imageFormat = fmt
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (imageFormat == ExportImageFormat.JPEG) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.card)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "JPEG Quality",
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.text
                                )
                                Text(
                                    text = "${jpegQuality.roundToInt()}%",
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.accent
                                )
                            }
                            Slider(
                                value = jpegQuality,
                                onValueChange = { jpegQuality = it },
                                valueRange = 50f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.accent,
                                    activeTrackColor = colors.accent
                                )
                            )
                            HorizontalDivider(color = colors.line.copy(alpha = 0.25f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (preserveExif) "Preserve EXIF metadata" else "Strip EXIF metadata",
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.text
                                    )
                                    Text(
                                        text = if (preserveExif) {
                                            "Keep camera, date & GPS info when available"
                                        } else {
                                            "Remove EXIF tags for privacy"
                                        },
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 11.5.sp,
                                        color = colors.muted
                                    )
                                }
                                Switch(
                                    checked = preserveExif,
                                    onCheckedChange = { preserveExif = it }
                                )
                            }
                        }
                    }
                }
                ImageExportTab.PDF -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "PDF PAGE SIZE",
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            color = colors.muted
                        )
                        val options = PdfPageSizeOption.entries
                        options.forEachIndexed { idx, opt ->
                            val isSelected = pageSizeOption == opt
                            val shape = orionSegmentedShape(idx, options.size, selected = isSelected)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(if (isSelected) colors.accent else colors.card)
                                    .clickable { pageSizeOption = opt }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = opt.label,
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isSelected) colors.ink else colors.text
                                    )
                                    Text(
                                        text = opt.subtitle,
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 11.5.sp,
                                        color = if (isSelected) colors.ink.copy(alpha = 0.8f) else colors.muted
                                    )
                                }
                                if (isSelected) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, tint = colors.ink, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                ImageExportTab.TEXT_FALLBACK -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.card)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = ExpressiveTokens.OrionAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Offline text extraction (OCR) unavailable",
                                fontFamily = LocalAppFont.current,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text
                            )
                        }
                        Text(
                            text = "FILO operates strictly offline without an OCR engine bundled. You can export this image's resolution, file details, and EXIF metadata as a .txt report.",
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            color = colors.muted,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            if (isExporting) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.card)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (progressTotal > 1) "Processing $progressCurrent of $progressTotal..." else "Exporting...",
                        fontFamily = LocalAppFont.current,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text
                    )
                    LinearProgressIndicator(
                        color = colors.accent,
                        trackColor = colors.line.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxWidth().clip(CircleShape)
                    )
                }
            }

            if (statusError != null) {
                Text(
                    text = statusError!!,
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f))
                        .padding(12.dp)
                )
            }

            ExportDestinationButtons(
                enabled = !isExporting && files.isNotEmpty(),
                onChooseFiloFolder = {
                    pendingDestinationAction = { dest -> runExport(dest) }
                    showFolderPicker = true
                },
                onChooseSafFolder = {
                    safTreeLauncher.launch(null)
                },
                onShareDirect = {
                    runExport(ExportDestination.ShareOnly)
                }
            )
        }
    }
}

@Composable
private fun ExportChoiceChip(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) colors.accent else colors.card)
            .border(
                1.dp,
                if (selected) colors.accent else colors.line.copy(alpha = colors.lineAlpha),
                CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.ink else colors.text,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            fontFamily = LocalAppFont.current,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.ink else colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ExportDestinationButtons(
    enabled: Boolean,
    onChooseFiloFolder: () -> Unit,
    onChooseSafFolder: () -> Unit,
    onShareDirect: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "DESTINATION",
            fontFamily = LocalAppFont.current,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = colors.muted
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onChooseFiloFolder,
                enabled = enabled,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Save to Folder",
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = onShareDirect,
                enabled = enabled,
                shape = CircleShape,
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Share",
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        OutlinedButton(
            onClick = onChooseSafFolder,
            enabled = enabled,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(42.dp)
        ) {
            Icon(Icons.Outlined.DriveFileMove, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Choose via System Picker (SAF / SD Card)",
                fontFamily = LocalAppFont.current,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
