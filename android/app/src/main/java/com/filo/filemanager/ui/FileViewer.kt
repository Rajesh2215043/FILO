package com.filo.filemanager.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun FileViewerScreen(fileItem: FileItem, onClose: () -> Unit, cornerRoundness: Float = 0.5f) {
    val colors = ExpressiveTheme.colors
    BackHandler { onClose() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .navigationBarsPadding()
    ) {
        OrionTopBar(
            title = fileItem.name,
            subtitle = fileItem.size,
            onBack = onClose
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val file = File(fileItem.path)
            val isText = listOf(
                ".txt", ".log", ".md", ".json", ".xml", ".html", ".htm", ".csv",
                ".kt", ".java", ".py", ".js", ".ts", ".css", ".sh", ".yaml", ".yml",
                ".properties", ".conf", ".ini"
            ).any { fileItem.name.endsWith(it, ignoreCase = true) }

            when {
                fileItem.name.endsWith(".pdf", ignoreCase = true) -> PdfViewer(file, cornerRoundness)
                fileItem.name.endsWith(".zip", ignoreCase = true) -> ZipViewer(file)
                isText || fileItem.type == "doc" -> TextViewer(file)
                else -> TextViewer(file)
            }
        }
    }
}

@Composable
fun PdfViewer(file: File, cornerRoundness: Float = 0.5f) {
    val context = LocalContext.current
    val colors = ExpressiveTheme.colors
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var needsPassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var isDecrypting by remember { mutableStateOf(false) }
    var decryptedFile by remember { mutableStateOf<File?>(null) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(file, decryptedFile) {
        val targetFile = decryptedFile ?: file
        withContext(Dispatchers.IO) {
            try {
                val fileDescriptor = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(fileDescriptor)
                pdfRenderer = renderer
                pageCount = renderer.pageCount
                needsPassword = false
                errorMsg = null
            } catch (_: SecurityException) {
                needsPassword = true
            } catch (e: Exception) {
                if (e.message?.contains("password") == true || e.message?.contains("cannot create document") == true) {
                    needsPassword = true
                } else {
                    errorMsg = e.message
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pdfRenderer?.close()
            decryptedFile?.delete()
        }
    }

    if (needsPassword) {
        AlertDialog(
            onDismissRequest = { /* Cannot dismiss without unlock */ },
            containerColor = colors.container,
            shape = RoundedCornerShape(28.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OrionTonalIcon(
                        icon = Icons.Outlined.Lock,
                        accent = ExpressiveColors.OrionAmber,
                        size = 40.dp
                    )
                    Text(
                        text = stringResource(R.string.file_password_required),
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.pdf_password_protected),
                        fontFamily = LocalAppFont.current,
                        color = colors.muted
                    )
                    if (errorMsg != null) {
                        Text(
                            text = errorMsg ?: "",
                            fontFamily = LocalAppFont.current,
                            color = ExpressiveColors.OrionRose,
                            fontSize = 12.sp
                        )
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.password_label), fontFamily = LocalAppFont.current) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.card,
                            unfocusedContainerColor = colors.card,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.line.copy(alpha = colors.lineAlpha),
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isDecrypting) {
                        ExpressiveCircularLoader(size = 24.dp, strokeWidth = 2.5.dp, color = colors.accent)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isDecrypting = true
                        errorMsg = null
                        coroutineScope.launch(Dispatchers.IO) {
                            try {
                                val doc = com.tom_roush.pdfbox.pdmodel.PDDocument.load(file, password)
                                doc.setAllSecurityToBeRemoved(true)
                                val tempFile = File(context.cacheDir, "decrypted_${System.currentTimeMillis()}.pdf")
                                doc.save(tempFile)
                                doc.close()
                                decryptedFile = tempFile
                            } catch (e: Exception) {
                                errorMsg = "Invalid password or error: ${e.message}"
                            } finally {
                                isDecrypting = false
                            }
                        }
                    },
                    enabled = !isDecrypting && password.isNotEmpty(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                ) {
                    Text(stringResource(R.string.unlock_action), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    when {
        errorMsg != null && !needsPassword -> {
            OrionEmptyState(
                icon = Icons.Outlined.PictureAsPdf,
                title = stringResource(R.string.file_cannot_open_pdf),
                body = stringResource(R.string.error_opening_pdf, errorMsg!!),
                accent = ExpressiveColors.OrionRose
            )
        }
        pageCount > 0 && !needsPassword -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(pageCount) { index ->
                    PdfPageImage(pdfRenderer, index)
                }
            }
        }
        !needsPassword -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ExpressiveCircularLoader(size = 40.dp, strokeWidth = 3.dp, color = colors.accent)
            }
        }
    }
}

@Composable
fun PdfPageImage(pdfRenderer: PdfRenderer?, pageIndex: Int) {
    val colors = ExpressiveTheme.colors
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(pdfRenderer, pageIndex) {
        if (pdfRenderer != null) {
            withContext(Dispatchers.IO) {
                synchronized(pdfRenderer) {
                    try {
                        val page = pdfRenderer.openPage(pageIndex)
                        val w = (page.width * 2.5).toInt()
                        val h = (page.height * 2.5).toInt()
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val canvas = android.graphics.Canvas(bmp)
                        canvas.drawColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        bitmap = bmp
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = stringResource(R.string.page_number, pageIndex + 1),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp)),
            contentScale = ContentScale.FillWidth
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.container),
            contentAlignment = Alignment.Center
        ) {
            ExpressiveCircularLoader(size = 30.dp, strokeWidth = 2.5.dp, color = colors.accent)
        }
    }
}

@Composable
fun TextViewer(file: File) {
    val colors = ExpressiveTheme.colors
    var textContent by remember { mutableStateOf("Loading…") }

    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            try {
                val inputStream = file.inputStream()
                val buffer = ByteArray(2 * 1024 * 1024)
                val bytesRead = inputStream.read(buffer)
                val text = if (bytesRead > 0) String(buffer, 0, bytesRead) else ""
                textContent = if (file.length() > 2 * 1024 * 1024) "$text\n\n… [File truncated at 2MB]" else text
                inputStream.close()
            } catch (e: Exception) {
                textContent = "Error reading file: ${e.message}"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(22.dp))
    ) {
        SelectionContainer {
            Text(
                text = textContent,
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = colors.text,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            )
        }
    }
}

@Composable
fun ZipViewer(file: File) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<java.util.zip.ZipEntry>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            try {
                val zipFile = java.util.zip.ZipFile(file)
                val entryList = zipFile.entries().toList().filter { !it.isDirectory }
                entries = entryList.sortedBy { it.name }
                zipFile.close()
            } catch (e: Exception) {
                errorMsg = e.message
            } finally {
                isLoading = false
            }
        }
    }

    when {
        isLoading -> OrionListSkeleton(rows = 6)
        errorMsg != null -> {
            OrionEmptyState(
                icon = Icons.Outlined.FolderZip,
                title = stringResource(R.string.file_cannot_inspect_archive),
                body = stringResource(R.string.error_opening_zip, errorMsg!!),
                accent = ExpressiveColors.OrionRose
            )
        }
        else -> {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                itemsIndexed(entries) { index, entry ->
                    val shape = orionSegmentedShape(index, entries.size, outerRadius = 18.dp, innerRadius = 6.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(colors.container)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OrionTonalIcon(
                            icon = Icons.AutoMirrored.Outlined.InsertDriveFile,
                            accent = ExpressiveColors.OrionPurple,
                            size = 36.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                fontFamily = LocalAppFont.current,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sizeStr = if (entry.size > 0) Formatter.formatFileSize(context, entry.size) else "Unknown size"
                            Text(
                                text = sizeStr,
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.5.sp,
                                color = colors.muted
                            )
                        }
                    }
                }
            }
        }
    }
}
