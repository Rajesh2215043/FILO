package com.filo.filemanager.ui.office

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.filo.filemanager.AppAction
import com.filo.filemanager.FileItem
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.ExpressiveCircularLoader
import com.filo.filemanager.ui.appGradientBackground
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.OrionShapes
import com.filo.filemanager.ui.expressive.OrionTonalIcon
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.getMimeTypeForFile
import com.filo.filemanager.ui.openFileInExternalApp
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

/**
 * High-fidelity 100% offline Rich Document Viewer for .docx, .doc, .rtf, and .odt files.
 * Uses a strictly sandboxed Android WebView (no network loads, no JS, no file/content access)
 * hydrated purely with locally parsed semantic HTML + inline base64 images.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RichDocumentViewerScreen(
    fileItem: FileItem,
    onClose: () -> Unit,
    onAction: (AppAction) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current

    var docData by remember { mutableStateOf<RichDocumentData?>(null) }
    var textZoomPercent by remember { mutableIntStateOf(100) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchIndex by remember { mutableIntStateOf(0) }
    var totalMatches by remember { mutableIntStateOf(0) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedHtmlKey by remember { mutableStateOf("") }

    LaunchedEffect(fileItem.path) {
        docData = null
        searchOpen = false
        searchQuery = ""
        lastLoadedHtmlKey = ""
        val parsed = withContext(Dispatchers.IO) {
            RichDocumentParser.parse(File(fileItem.path))
        }
        docData = parsed
    }

    LaunchedEffect(searchQuery, webViewRef, docData) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (searchQuery.isBlank()) {
            wv.clearMatches()
            activeMatchIndex = 0
            totalMatches = 0
        } else {
            wv.findAllAsync(searchQuery)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
            webViewRef = null
        }
    }

    BackHandler {
        when {
            searchOpen -> {
                searchOpen = false
                searchQuery = ""
                webViewRef?.clearMatches()
            }
            showMoreMenu -> showMoreMenu = false
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .appGradientBackground()
    ) {
        val data = docData
        when {
            data == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ExpressiveCircularLoader(size = 44.dp, strokeWidth = 4.dp, color = colors.accent)
                        Text(
                            text = "Formatting document…",
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.sp,
                            color = colors.muted
                        )
                    }
                }
            }

            data.errorMessage != null && data.bodyHtml.isBlank() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(24.dp)
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.text)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OrionTonalIcon(
                            icon = Icons.Outlined.Description,
                            accent = ExpressiveTokens.OrionRose,
                            size = 64.dp,
                            shape = OrionShapes.Cookie9Shape
                        )
                        Text(
                            text = "Unable to open document",
                            fontFamily = LocalAppFont.current,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text
                        )
                        Text(
                            text = data.errorMessage,
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.sp,
                            color = colors.muted
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                openFileInExternalApp(context, fileItem, getMimeTypeForFile(fileItem.name)) { msg ->
                                    onAction(AppAction.ShowToast(msg))
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.ink
                            )
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open With", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                }
            }

            else -> {
                val themedHtml = remember(data, colors.isDark, textZoomPercent) {
                    data.buildThemedHtml(isDark = colors.isDark, textZoomPercent = textZoomPercent)
                }
                val htmlRenderKey = remember(data, colors.isDark, textZoomPercent) {
                    "${fileItem.path}|${colors.isDark}|$textZoomPercent"
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    // ── Top Toolbar ──
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.container)
                            .border(0.5.dp, colors.line.copy(alpha = 0.25f))
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.text
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = fileItem.name,
                                fontFamily = LocalAppFont.current,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.accent.copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = data.formatLabel,
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.accent
                                    )
                                }
                                if (data.wordCount > 0) {
                                    Text(
                                        text = "${data.wordCount} words",
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 11.sp,
                                        color = colors.muted
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                haptics.tap()
                                searchOpen = !searchOpen
                                if (!searchOpen) {
                                    searchQuery = ""
                                    webViewRef?.clearMatches()
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Find in document",
                                tint = if (searchOpen) colors.accent else colors.text,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptics.tap()
                                onAction(AppAction.ToggleViewerTheme(colors.isDark))
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (colors.isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = if (colors.isDark) "Switch to Light Mode" else "Switch to Dark Mode",
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    showMoreMenu = true
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = "Document options",
                                    tint = colors.text,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                containerColor = colors.container
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(Icons.Outlined.TextDecrease, null, tint = colors.text, modifier = Modifier.size(18.dp))
                                            Text("Text size: $textZoomPercent%", fontFamily = LocalAppFont.current, color = colors.text)
                                        }
                                    },
                                    trailingIcon = {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "A-",
                                                fontFamily = LocalAppFont.current,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.accent,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable {
                                                        haptics.tap()
                                                        textZoomPercent = (textZoomPercent - 15).coerceAtLeast(70)
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                            Text(
                                                text = "A+",
                                                fontFamily = LocalAppFont.current,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.accent,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable {
                                                        haptics.tap()
                                                        textZoomPercent = (textZoomPercent + 15).coerceAtMost(190)
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    },
                                    onClick = {}
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Outlined.Print, null, tint = colors.text) },
                                    text = { Text("Print / Export PDF", fontFamily = LocalAppFont.current, color = colors.text) },
                                    onClick = {
                                        showMoreMenu = false
                                        val wv = webViewRef ?: return@DropdownMenuItem
                                        runCatching {
                                            val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                                            val jobName = fileItem.name.substringBeforeLast('.')
                                            pm?.print(
                                                jobName,
                                                wv.createPrintDocumentAdapter(jobName),
                                                PrintAttributes.Builder().build()
                                            )
                                        }.onFailure {
                                            onAction(AppAction.ShowToast("Print service unavailable"))
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = colors.text) },
                                    text = { Text("Copy Document Text", fontFamily = LocalAppFont.current, color = colors.text) },
                                    onClick = {
                                        showMoreMenu = false
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText(fileItem.name, data.plainText))
                                        onAction(AppAction.ShowToast("Document text copied"))
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Outlined.Share, null, tint = colors.text) },
                                    text = { Text("Share File", fontFamily = LocalAppFont.current, color = colors.text) },
                                    onClick = {
                                        showMoreMenu = false
                                        runCatching {
                                            val f = File(fileItem.path)
                                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = getMimeTypeForFile(fileItem.name)
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Share ${fileItem.name}"))
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = colors.text) },
                                    text = { Text("Open With External App", fontFamily = LocalAppFont.current, color = colors.text) },
                                    onClick = {
                                        showMoreMenu = false
                                        openFileInExternalApp(context, fileItem, getMimeTypeForFile(fileItem.name)) { msg ->
                                            onAction(AppAction.ShowToast(msg))
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // ── Inline Find Bar ──
                    AnimatedVisibility(
                        visible = searchOpen,
                        enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                        exit = shrinkVertically(tween(160)) + fadeOut(tween(130))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.container)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                placeholder = {
                                    Text("Find in document…", fontFamily = LocalAppFont.current, fontSize = 13.sp)
                                },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            if (searchQuery.isNotBlank()) {
                                Text(
                                    text = if (totalMatches > 0) "${activeMatchIndex + 1}/$totalMatches" else "0",
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 12.sp,
                                    color = colors.muted
                                )
                                IconButton(
                                    onClick = { webViewRef?.findNext(false) },
                                    enabled = totalMatches > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match")
                                }
                                IconButton(
                                    onClick = { webViewRef?.findNext(true) },
                                    enabled = totalMatches > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match")
                                }
                            }
                            IconButton(
                                onClick = {
                                    searchOpen = false
                                    searchQuery = ""
                                    webViewRef?.clearMatches()
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close find")
                            }
                        }
                    }

                    // ── Locked-down 100% Offline WebView ──
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        factory = { ctx ->
                            createSandboxedOfflineWebView(ctx) { active, count ->
                                activeMatchIndex = active
                                totalMatches = count
                            }.also { wv ->
                                webViewRef = wv
                            }
                        },
                        update = { wv ->
                            wv.setBackgroundColor(if (colors.isDark) AndroidColor.parseColor("#111216") else AndroidColor.parseColor("#FAF9F7"))
                            if (lastLoadedHtmlKey != htmlRenderKey) {
                                lastLoadedHtmlKey = htmlRenderKey
                                wv.loadDataWithBaseURL(null, themedHtml, "text/html", "UTF-8", null)
                            }
                        }
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createSandboxedOfflineWebView(
    context: Context,
    onFindResult: (activeOrdinal: Int, numberOfMatches: Int) -> Unit
): WebView {
    return WebView(context).apply {
        settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            blockNetworkLoads = true
            loadsImagesAutomatically = true
            domStorageEnabled = false
            databaseEnabled = false
            setGeolocationEnabled(false)
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            onFindResult(activeMatchOrdinal, numberOfMatches)
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                // Keep 100% offline inside the viewer; block external navigation
                return true
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val scheme = request?.url?.scheme?.lowercase() ?: ""
                if (scheme == "data" || scheme == "about") {
                    return null
                }
                return WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    403,
                    "Offline Blocked",
                    emptyMap(),
                    ByteArrayInputStream(ByteArray(0))
                )
            }
        }
    }
}
