package com.filo.filemanager.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.filo.filemanager.AppAction
import com.filo.filemanager.FileItem
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipFile

private data class EpubChapter(val title: String, val entryPath: String, val html: String)
private data class EpubBook(val title: String, val chapters: List<EpubChapter>)

private val comicImgExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookAndComicViewerScreen(
    fileItem: FileItem,
    isViewerDark: Boolean,
    onClose: () -> Unit,
    onAction: (AppAction) -> Unit
) {
    val ext = remember(fileItem.name) { fileItem.name.substringAfterLast('.', "").lowercase(Locale.ROOT) }
    BackHandler { onClose() }
    if (ext == "epub") {
        EpubReaderContent(fileItem, isViewerDark, onClose, onAction)
    } else {
        ComicReaderContent(fileItem, isViewerDark, onClose, onAction)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EpubReaderContent(
    fileItem: FileItem,
    isViewerDark: Boolean,
    onClose: () -> Unit,
    onAction: (AppAction) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var book by remember(fileItem.path) { mutableStateOf<EpubBook?>(null) }
    var error by remember(fileItem.path) { mutableStateOf<String?>(null) }
    var chapterIndex by remember(fileItem.path) {
        mutableIntStateOf(ViewerPersistence.getLastPage(context, fileItem.path))
    }
    var fontSizePx by remember { mutableIntStateOf(17) }
    var showToc by remember { mutableStateOf(false) }

    LaunchedEffect(fileItem.path) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching { parseEpub(File(fileItem.path)) }
        }
        loaded.onSuccess {
            book = it
            if (chapterIndex >= it.chapters.size) chapterIndex = 0
        }.onFailure {
            error = it.localizedMessage ?: "Failed to open EPUB"
        }
    }

    LaunchedEffect(fileItem.path, chapterIndex) {
        if (book != null) ViewerPersistence.saveLastPage(context, fileItem.path, chapterIndex)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isViewerDark) Color(0xFF121212) else Color(0xFFFAF8F3))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.container)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book?.title ?: fileItem.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalAppFont.current,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val total = book?.chapters?.size ?: 0
                if (total > 0) {
                    Text(
                        text = "Chapter ${chapterIndex + 1} / $total",
                        fontSize = 11.5.sp,
                        color = colors.muted
                    )
                }
            }
            IconButton(onClick = { fontSizePx = (fontSizePx - 2).coerceAtLeast(12) }) {
                Icon(Icons.Outlined.TextDecrease, contentDescription = "Smaller text", tint = colors.text)
            }
            IconButton(onClick = { fontSizePx = (fontSizePx + 2).coerceAtMost(30) }) {
                Icon(Icons.Outlined.TextIncrease, contentDescription = "Larger text", tint = colors.text)
            }
            IconButton(onClick = { onAction(AppAction.ToggleViewerTheme(isViewerDark)) }) {
                Icon(
                    if (isViewerDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                    contentDescription = "Theme",
                    tint = colors.text
                )
            }
            if ((book?.chapters?.size ?: 0) > 1) {
                IconButton(onClick = { showToc = true }) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = "Chapters", tint = colors.text)
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                error != null -> {
                    Text(error!!, color = colors.text, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                }
                book == null -> {
                    ExpressiveCircularLoader(size = 38.dp, color = colors.accent, modifier = Modifier.align(Alignment.Center))
                }
                else -> {
                    val chap = book!!.chapters.getOrNull(chapterIndex)
                    if (chap != null) {
                        val bgHex = if (isViewerDark) "#121212" else "#FAF8F3"
                        val fgHex = if (isViewerDark) "#E8E6E1" else "#1F1D1A"
                        val styledHtml = remember(chap.html, isViewerDark, fontSizePx) {
                            """
                            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"/>
                            <style>
                              body { background:$bgHex; color:$fgHex; font-size:${fontSizePx}px; line-height:1.65; font-family:serif; padding:18px; margin:0; word-wrap:break-word; }
                              img { max-width:100%; height:auto; }
                              h1,h2,h3 { line-height:1.3; }
                              a { color:#60A5FA; }
                            </style></head><body>${chap.html}</body></html>
                            """.trimIndent()
                        }
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = false
                                    settings.allowFileAccess = false
                                    webViewClient = WebViewClient()
                                }
                            },
                            update = { wv ->
                                wv.loadDataWithBaseURL(null, styledHtml, "text/html", "UTF-8", null)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        val chapters = book?.chapters.orEmpty()
        if (chapters.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.container)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(enabled = chapterIndex > 0, onClick = { chapterIndex-- }) {
                    Text("Prev")
                }
                Text("${chapterIndex + 1} / ${chapters.size}", fontSize = 12.sp, color = colors.muted)
                TextButton(enabled = chapterIndex < chapters.lastIndex, onClick = { chapterIndex++ }) {
                    Text("Next")
                }
            }
        }
    }

    if (showToc) {
        ModalBottomSheet(onDismissRequest = { showToc = false }, containerColor = colors.container) {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(horizontal = 16.dp)) {
                itemsIndexed(book?.chapters.orEmpty()) { idx, chap ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (idx == chapterIndex) colors.accent.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable {
                                chapterIndex = idx
                                showToc = false
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = chap.title.ifBlank { "Chapter ${idx + 1}" },
                            color = if (idx == chapterIndex) colors.accent else colors.text,
                            fontWeight = if (idx == chapterIndex) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ComicReaderContent(
    fileItem: FileItem,
    isViewerDark: Boolean,
    onClose: () -> Unit,
    onAction: (AppAction) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var pageFiles by remember(fileItem.path) { mutableStateOf<List<File>>(emptyList()) }
    var loading by remember(fileItem.path) { mutableStateOf(true) }
    var error by remember(fileItem.path) { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    val listState = rememberLazyListState()
    val extractDir = remember(fileItem.path) {
        File(context.cacheDir, "comic_${Integer.toHexString(fileItem.path.hashCode())}")
    }

    LaunchedEffect(fileItem.path) {
        loading = true
        val res = withContext(Dispatchers.IO) {
            runCatching { extractComicPages(File(fileItem.path), extractDir) }
        }
        res.onSuccess {
            pageFiles = it
            loading = false
            val saved = ViewerPersistence.getLastPage(context, fileItem.path)
            if (saved in 1 until it.size) listState.scrollToItem(saved)
        }.onFailure {
            error = it.localizedMessage ?: "Failed to open comic archive"
            loading = false
        }
    }

    val currentPage by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    LaunchedEffect(currentPage, pageFiles.size) {
        if (pageFiles.isNotEmpty()) ViewerPersistence.saveLastPage(context, fileItem.path, currentPage)
    }

    DisposableEffect(extractDir) {
        onDispose { runCatching { extractDir.deleteRecursively() } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isViewerDark) Color.Black else Color(0xFFF3F4F6))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().background(colors.container).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(fileItem.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pageFiles.isNotEmpty()) {
                    Text("Page ${currentPage + 1} / ${pageFiles.size}", fontSize = 11.5.sp, color = colors.muted)
                }
            }
            if (scale > 1.05f) {
                IconButton(onClick = { scale = 1f }) {
                    Icon(Icons.Outlined.FitScreen, contentDescription = "Reset zoom", tint = colors.accent)
                }
            }
            IconButton(onClick = { onAction(AppAction.ToggleViewerTheme(isViewerDark)) }) {
                Icon(if (isViewerDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, contentDescription = "Theme", tint = colors.text)
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 3.5f)
                    }
                }
        ) {
            when {
                loading -> ExpressiveCircularLoader(size = 38.dp, color = colors.accent, modifier = Modifier.align(Alignment.Center))
                error != null -> Text(error!!, color = colors.text, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                pageFiles.isEmpty() -> Text("No comic images found in archive.", color = colors.text, modifier = Modifier.align(Alignment.Center))
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(pageFiles, key = { _, f -> f.name }) { _, imgFile ->
                            ComicPageImage(imgFile)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComicPageImage(file: File) {
    val bmp by produceState<Bitmap?>(initialValue = null, key1 = file.absolutePath) {
        value = withContext(Dispatchers.IO) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > 1440) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
    val b = bmp
    if (b != null) {
        Image(
            bitmap = b.asImageBitmap(),
            contentDescription = file.name,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        Box(modifier = Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
            ExpressiveCircularLoader(size = 22.dp, color = ExpressiveTheme.colors.accent)
        }
    }
}

private fun parseEpub(file: File): EpubBook {
    ZipFile(file).use { zip ->
        val containerXml = zip.getEntry("META-INF/container.xml")
            ?.let { zip.getInputStream(it).bufferedReader().use { r -> r.readText() } }
        val opfPath = containerXml?.let { extractOpfPath(it) }
            ?: zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf", true) }?.name
            ?: error("Invalid EPUB: missing OPF package file")
        val opfDir = opfPath.substringBeforeLast('/', "")
        val opfXml = zip.getEntry(opfPath)?.let { zip.getInputStream(it).bufferedReader().use { r -> r.readText() } }
            ?: error("Could not read $opfPath")

        var title = file.nameWithoutExtension
        val manifest = HashMap<String, String>()
        val spine = ArrayList<String>()

        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(StringReader(opfXml))
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.lowercase(Locale.ROOT)) {
                    "title" -> parser.nextText().trim().takeIf { it.isNotEmpty() }?.let { title = it }
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id")
                        val href = parser.getAttributeValue(null, "href")
                        if (!id.isNullOrBlank() && !href.isNullOrBlank()) manifest[id] = href
                    }
                    "itemref" -> parser.getAttributeValue(null, "idref")?.let { spine.add(it) }
                }
            }
            event = parser.next()
        }

        val chapters = ArrayList<EpubChapter>()
        spine.forEachIndexed { idx, idRef ->
            val href = manifest[idRef] ?: return@forEachIndexed
            val entryPath = if (opfDir.isEmpty()) href else "$opfDir/$href"
            val entry = zip.getEntry(entryPath) ?: zip.getEntry(href) ?: return@forEachIndexed
            val raw = zip.getInputStream(entry).bufferedReader().use { it.readText() }
            val body = Regex("<body[^>]*>([\\s\\S]*?)</body>", RegexOption.IGNORE_CASE)
                .find(raw)?.groupValues?.getOrNull(1) ?: raw
            val chapTitle = Regex("<h[1-3][^>]*>([\\s\\S]*?)</h[1-3]>", RegexOption.IGNORE_CASE)
                .find(body)?.groupValues?.getOrNull(1)
                ?.replace(Regex("<[^>]+>"), "")?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "Chapter ${idx + 1}"
            chapters.add(EpubChapter(chapTitle, entryPath, body))
        }
        if (chapters.isEmpty()) {
            zip.entries().asSequence()
                .filter { !it.isDirectory && (it.name.endsWith(".xhtml", true) || it.name.endsWith(".html", true)) }
                .sortedBy { it.name }
                .forEachIndexed { idx, entry ->
                    val raw = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                    chapters.add(EpubChapter("Chapter ${idx + 1}", entry.name, raw))
                }
        }
        return EpubBook(title, chapters)
    }
}

private fun extractOpfPath(containerXml: String): String? {
    val m = Regex("full-path=\"([^\"]+)\"").find(containerXml)
    return m?.groupValues?.getOrNull(1)
}

private fun extractComicPages(archiveFile: File, targetDir: File): List<File> {
    if (targetDir.exists()) targetDir.deleteRecursively()
    targetDir.mkdirs()
    val ext = archiveFile.extension.lowercase(Locale.ROOT)
    if (ext == "cbr") {
        // Use bundled unrar5j (be.stef.rar.Unrar5j) for CBR archives
        be.stef.rar.Unrar5j.extract(archiveFile.absolutePath, targetDir.absolutePath, null)
        return targetDir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase(Locale.ROOT) in comicImgExts }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .toList()
    } else {
        ZipFile(archiveFile).use { zip ->
            val entries = zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in comicImgExts }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .toList()
            entries.forEachIndexed { idx, entry ->
                val safeName = entry.name.substringAfterLast('/').substringAfterLast('\\')
                val out = File(targetDir, String.format(Locale.US, "%04d_%s", idx, safeName))
                zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
            }
        }
    }
    return targetDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
}
