package com.filo.filemanager.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.ui.expressive.ExpressiveColors
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.launch
import java.io.File

private enum class PdfToolTab { MENU, SPLIT, ROTATE, SIGN }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsBottomSheet(
    pdfFile: File,
    currentPage: Int,
    pageCount: Int,
    onDismiss: () -> Unit,
    onCreatedPdf: (File) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(PdfToolTab.MENU) }
    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var pageSpec by remember { mutableStateOf("${currentPage + 1}") }
    var rotateCurrentOnly by remember { mutableStateOf(true) }

    // Freehand signature / highlight state
    var drawSize by remember { mutableStateOf(IntSize.Zero) }
    var strokes by remember { mutableStateOf<List<List<Pair<Float, Float>>>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var inkColor by remember { mutableStateOf(Color(0xFF1A56DB)) }
    var isHighlight by remember { mutableStateOf(false) }

    val mergePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            busy = true
            scope.launch {
                val res = PdfToolsHelper.mergePdfs(context, pdfFile, uris)
                busy = false
                res.onSuccess {
                    Toast.makeText(context, "Saved ${it.name}", Toast.LENGTH_LONG).show()
                    onCreatedPdf(it)
                    onDismiss()
                }.onFailure {
                    statusMessage = it.localizedMessage ?: "Merge failed"
                }
            }
        }
    }

    val imagesPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            busy = true
            scope.launch {
                val res = PdfToolsHelper.imagesToPdf(context, uris, "filo_images")
                busy = false
                res.onSuccess {
                    Toast.makeText(context, "Saved ${it.name}", Toast.LENGTH_LONG).show()
                    onCreatedPdf(it)
                    onDismiss()
                }.onFailure {
                    statusMessage = it.localizedMessage ?: "Image conversion failed"
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (tab != PdfToolTab.MENU) {
                        IconButton(onClick = { tab = PdfToolTab.MENU }) {
                            Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = colors.text)
                        }
                    }
                    Text(
                        text = when (tab) {
                            PdfToolTab.MENU -> "Offline PDF Tools"
                            PdfToolTab.SPLIT -> "Extract / Reorder Pages"
                            PdfToolTab.ROTATE -> "Rotate Pages"
                            PdfToolTab.SIGN -> "Sign / Highlight Page ${currentPage + 1}"
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = LocalAppFont.current,
                        color = colors.text
                    )
                }
                if (busy) ExpressiveCircularLoader(size = 20.dp, strokeWidth = 2.5.dp, color = colors.accent)
            }

            statusMessage?.let { msg ->
                Text(msg, color = ExpressiveColors.OrionRose, fontSize = 12.5.sp)
            }

            when (tab) {
                PdfToolTab.MENU -> {
                    PdfToolRow(Icons.Outlined.MergeType, "Merge PDFs", "Combine this PDF with others", ExpressiveColors.OrionBlue) {
                        mergePicker.launch(arrayOf("application/pdf"))
                    }
                    PdfToolRow(Icons.Outlined.ContentCut, "Split / Extract / Reorder", "Pick pages like 1-3, 5 or reversed order", ExpressiveColors.OrionPurple) {
                        tab = PdfToolTab.SPLIT
                    }
                    PdfToolRow(Icons.Outlined.RotateRight, "Rotate Pages", "Rotate current page or entire document", ExpressiveColors.OrionTeal) {
                        tab = PdfToolTab.ROTATE
                    }
                    PdfToolRow(Icons.Outlined.Collections, "Images to PDF", "Convert selected photos into a PDF", ExpressiveColors.OrionGreen) {
                        imagesPicker.launch(arrayOf("image/*"))
                    }
                    PdfToolRow(Icons.Outlined.Draw, "Sign / Markup Page", "Add freehand signature or highlight", ExpressiveColors.OrionAmber) {
                        tab = PdfToolTab.SIGN
                    }
                }

                PdfToolTab.SPLIT -> {
                    Text(
                        text = "Enter 1-based page numbers or ranges (total: $pageCount). Order is preserved so you can also reorder (e.g., 3,1,2).",
                        fontSize = 12.5.sp,
                        color = colors.muted
                    )
                    OutlinedTextField(
                        value = pageSpec,
                        onValueChange = { pageSpec = it },
                        label = { Text("Pages (e.g. 1-3, 5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pageSpec = (pageCount downTo 1).joinToString(",") }) {
                            Text("Reverse all")
                        }
                        Button(
                            enabled = !busy,
                            onClick = {
                                val pages = PdfToolsHelper.parsePageRanges(pageSpec, pageCount)
                                if (pages.isEmpty()) {
                                    statusMessage = "Enter at least one valid page number (1-$pageCount)."
                                    return@Button
                                }
                                busy = true
                                statusMessage = null
                                scope.launch {
                                    val res = PdfToolsHelper.extractPages(context, pdfFile, pages)
                                    busy = false
                                    res.onSuccess {
                                        Toast.makeText(context, "Saved ${it.name}", Toast.LENGTH_LONG).show()
                                        onCreatedPdf(it)
                                        onDismiss()
                                    }.onFailure { statusMessage = it.localizedMessage ?: "Failed" }
                                }
                            }
                        ) {
                            Text("Save PDF copy")
                        }
                    }
                }

                PdfToolTab.ROTATE -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Checkbox(checked = rotateCurrentOnly, onCheckedChange = { rotateCurrentOnly = it })
                        Text("Only current page (${currentPage + 1})", fontSize = 13.5.sp, color = colors.text)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(90 to "90° CW", 180 to "180°", 270 to "90° CCW").forEach { (deg, label) ->
                            FilledTonalButton(
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        val targets = if (rotateCurrentOnly) listOf(currentPage) else null
                                        val res = PdfToolsHelper.rotatePdfPages(context, pdfFile, deg, targets)
                                        busy = false
                                        res.onSuccess {
                                            Toast.makeText(context, "Saved ${it.name}", Toast.LENGTH_LONG).show()
                                            onCreatedPdf(it)
                                            onDismiss()
                                        }.onFailure { statusMessage = it.localizedMessage ?: "Rotate failed" }
                                    }
                                }
                            ) {
                                Text(label, fontSize = 12.sp)
                            }
                        }
                    }
                }

                PdfToolTab.SIGN -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(
                            Color(0xFF1A56DB),
                            Color(0xFF111827),
                            Color(0xFFDC2626),
                            Color(0x66FACC15)
                        ).forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        width = if (inkColor == c) 3.dp else 1.dp,
                                        color = if (inkColor == c) colors.accent else colors.line,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        inkColor = c
                                        isHighlight = c.alpha < 0.8f
                                    }
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = { strokes = emptyList(); activeStroke = emptyList() }) {
                            Text("Clear")
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .border(1.dp, colors.line, RoundedCornerShape(18.dp))
                            .onSizeChanged { drawSize = it }
                            .pointerInput(drawSize) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        if (drawSize.width > 0 && drawSize.height > 0) {
                                            activeStroke = listOf((offset.x / drawSize.width) to (offset.y / drawSize.height))
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        if (drawSize.width > 0 && drawSize.height > 0) {
                                            val nx = (change.position.x / drawSize.width).coerceIn(0f, 1f)
                                            val ny = (change.position.y / drawSize.height).coerceIn(0f, 1f)
                                            activeStroke = activeStroke + (nx to ny)
                                        }
                                    },
                                    onDragEnd = {
                                        if (activeStroke.size >= 2) {
                                            strokes = strokes + listOf(activeStroke)
                                        }
                                        activeStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        if (strokes.isEmpty() && activeStroke.isEmpty()) {
                            Text(
                                "Draw signature or markup here",
                                color = Color.Gray,
                                fontSize = 13.sp,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = if (isHighlight) 18f else 6f
                            (strokes + listOfNotNull(activeStroke.takeIf { it.size >= 2 })).forEach { pts ->
                                val p = Path()
                                p.moveTo(pts[0].first * size.width, pts[0].second * size.height)
                                for (i in 1 until pts.size) {
                                    p.lineTo(pts[i].first * size.width, pts[i].second * size.height)
                                }
                                drawPath(
                                    path = p,
                                    color = inkColor,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }

                    Button(
                        enabled = !busy && strokes.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = PdfToolsHelper.stampInkOnPage(
                                    context = context,
                                    sourceFile = pdfFile,
                                    zeroBasedPage = currentPage,
                                    strokes = strokes,
                                    colorArgb = inkColor.toArgb(),
                                    strokeWidthRatio = if (isHighlight) 0.025f else 0.008f
                                )
                                busy = false
                                res.onSuccess {
                                    Toast.makeText(context, "Saved ${it.name}", Toast.LENGTH_LONG).show()
                                    onCreatedPdf(it)
                                    onDismiss()
                                }.onFailure { statusMessage = it.localizedMessage ?: "Failed to stamp ink" }
                            }
                        }
                    ) {
                        Text("Save signed PDF copy")
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun PdfToolRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = LocalAppFont.current, color = colors.text)
            Text(subtitle, fontSize = 12.sp, fontFamily = LocalAppFont.current, color = colors.muted)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.muted)
    }
}
