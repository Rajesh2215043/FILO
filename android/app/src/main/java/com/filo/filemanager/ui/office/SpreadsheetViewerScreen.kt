package com.filo.filemanager.ui.office

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.filo.filemanager.AppAction
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.ExpressiveCircularLoader
import com.filo.filemanager.ui.appGradientBackground
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.getMimeTypeForFile
import com.filo.filemanager.ui.openFileInExternalApp
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Built-in native Excel (.xlsx, .xlsm, .xls) & CSV/TSV viewer styled to match FILO's Orion design system.
 */
@Composable
fun SpreadsheetViewerScreen(
    fileItem: FileItem,
    onClose: () -> Unit,
    onAction: (AppAction) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var workbook by remember { mutableStateOf<WorkbookData?>(null) }
    var activeSheetIndex by remember { mutableIntStateOf(0) }
    var selectedCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchIdx by remember { mutableIntStateOf(0) }
    var textScale by remember { mutableFloatStateOf(1.0f) }
    var isBottomExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(fileItem.path) {
        workbook = null
        activeSheetIndex = 0
        selectedCell = null
        searchQuery = ""
        activeMatchIdx = 0
        val parsed = withContext(Dispatchers.IO) {
            SpreadsheetParser.parse(File(fileItem.path))
        }
        workbook = parsed
    }

    val sheets = workbook?.sheets.orEmpty()
    val currentSheet = sheets.getOrNull(activeSheetIndex)

    // Precompute column widths (in dp) for active sheet
    val density = LocalDensity.current
    val baseColWidthsDp = remember(currentSheet) {
        if (currentSheet == null) emptyList()
        else computeColumnWidthsDp(currentSheet)
    }
    val scaledColWidthsDp = remember(baseColWidthsDp, textScale) {
        baseColWidthsDp.map { (it * textScale).coerceIn(66f, 320f).dp }
    }

    // Precompute merged region anchor/skip lookups for active sheet
    val mergeLookup = remember(currentSheet) {
        if (currentSheet == null) {
            emptyMap<Long, MergedCellRegion>() to emptySet<Long>()
        } else {
            val anchors = HashMap<Long, MergedCellRegion>()
            val skipped = HashSet<Long>()
            for (m in currentSheet.mergedRegions) {
                anchors[cellKey(m.startRow, m.startCol)] = m
                for (r in m.startRow..m.endRow) {
                    for (c in m.startCol..m.endCol) {
                        if (r != m.startRow || c != m.startCol) {
                            skipped.add(cellKey(r, c))
                        }
                    }
                }
            }
            anchors to skipped
        }
    }

    // Search matches in active sheet
    val searchMatches = remember(currentSheet, searchQuery) {
        val q = searchQuery.trim()
        if (currentSheet == null || q.isEmpty()) emptyList()
        else {
            val hits = ArrayList<Pair<Int, Int>>()
            for (r in 0 until currentSheet.rowCount) {
                for (c in 0 until currentSheet.colCount) {
                    val v = currentSheet.getCell(r, c)?.value ?: continue
                    if (v.contains(q, ignoreCase = true)) {
                        hits.add(r to c)
                        if (hits.size >= 500) break
                    }
                }
                if (hits.size >= 500) break
            }
            hits
        }
    }
    val searchMatchSet = remember(searchMatches) {
        searchMatches.map { cellKey(it.first, it.second) }.toHashSet()
    }

    LaunchedEffect(searchMatches) {
        activeMatchIdx = 0
        val first = searchMatches.firstOrNull()
        if (first != null) {
            selectedCell = first
        }
    }

    val listState = rememberLazyListState()
    val horizontalScrollState = rememberScrollState()

    fun scrollToCell(row: Int, col: Int) {
        coroutineScope.launch {
            listState.animateScrollToItem(row.coerceAtLeast(0))
            val xPx = with(density) {
                scaledColWidthsDp.take(col).sumOf { it.value.toDouble() }.dp.roundToPx()
            }
            horizontalScrollState.animateScrollTo((xPx - 120).coerceAtLeast(0))
        }
    }

    BackHandler {
        when {
            searchOpen -> {
                searchOpen = false
                searchQuery = ""
            }
            isBottomExpanded -> isBottomExpanded = false
            selectedCell != null -> selectedCell = null
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .appGradientBackground()
    ) {
        val wb = workbook
        when {
            wb == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ExpressiveCircularLoader(size = 44.dp, strokeWidth = 4.dp, color = colors.accent)
                        Text(
                            text = "Loading spreadsheet…",
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.sp,
                            color = colors.muted
                        )
                    }
                }
            }

            wb.errorMessage != null && sheets.isEmpty() -> {
                SpreadsheetErrorView(
                    fileName = fileItem.name,
                    error = wb.errorMessage,
                    onBack = onClose,
                    onOpenExternal = { openFileInExternalApp(context, fileItem, getMimeTypeForFile(fileItem.name)) }
                )
            }

            currentSheet != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    // ── Top Bar ──
                    SpreadsheetTopBar(
                        fileItem = fileItem,
                        sheet = currentSheet,
                        searchOpen = searchOpen,
                        textScale = textScale,
                        onBack = onClose,
                        onToggleSearch = {
                            haptics.tap()
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        },
                        onCycleZoom = {
                            haptics.tap()
                            textScale = when {
                                textScale < 0.95f -> 1.0f
                                textScale < 1.15f -> 1.2f
                                textScale < 1.35f -> 1.4f
                                else -> 0.85f
                            }
                        },
                        onToggleTheme = {
                            haptics.tap()
                            onAction(AppAction.ToggleViewerTheme(colors.isDark))
                        }
                    )

                    // ── Search Bar ──
                    AnimatedVisibility(
                        visible = searchOpen,
                        enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                        exit = shrinkVertically(tween(160)) + fadeOut(tween(130))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.container)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        "Find in ${currentSheet.name}…",
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 13.sp
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            )
                            if (searchQuery.isNotBlank()) {
                                Text(
                                    text = if (searchMatches.isEmpty()) "0/0" else "${activeMatchIdx + 1}/${searchMatches.size}",
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.muted
                                )
                                IconButton(
                                    onClick = {
                                        if (searchMatches.isNotEmpty()) {
                                            activeMatchIdx = (activeMatchIdx - 1 + searchMatches.size) % searchMatches.size
                                            val hit = searchMatches[activeMatchIdx]
                                            selectedCell = hit
                                            scrollToCell(hit.first, hit.second)
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
                                }
                                IconButton(
                                    onClick = {
                                        if (searchMatches.isNotEmpty()) {
                                            activeMatchIdx = (activeMatchIdx + 1) % searchMatches.size
                                            val hit = searchMatches[activeMatchIdx]
                                            selectedCell = hit
                                            scrollToCell(hit.first, hit.second)
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
                                }
                            }
                        }
                    }

                    // ── Sheet Tabs ──
                    if (sheets.size > 1) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.container.copy(alpha = 0.85f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(sheets) { idx, sheet ->
                                val selected = idx == activeSheetIndex
                                ExpressiveChip(
                                    label = sheet.name,
                                    selected = selected,
                                    onClick = {
                                        haptics.tap()
                                        activeSheetIndex = idx
                                        selectedCell = null
                                        coroutineScope.launch {
                                            listState.scrollToItem(0)
                                            horizontalScrollState.scrollTo(0)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // ── Selected Cell Formula / Value Inspector ──
                    val sel = selectedCell
                    val selData = sel?.let { currentSheet.getCell(it.first, it.second) }
                    AnimatedVisibility(visible = sel != null) {
                        if (sel != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.card)
                                    .border(0.5.dp, colors.line.copy(alpha = colors.lineAlpha))
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.accent.copy(alpha = 0.16f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = cellAddressLabel(sel.first, sel.second),
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.accent
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selData?.value?.ifEmpty { "(Empty)" } ?: "(Empty)",
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 13.sp,
                                        color = colors.text,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!selData?.formula.isNullOrBlank()) {
                                        Text(
                                            text = "fx ${selData!!.formula}",
                                            fontFamily = LocalAppFont.current,
                                            fontSize = 11.sp,
                                            color = colors.accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (!selData?.value.isNullOrEmpty()) {
                                    IconButton(
                                        onClick = {
                                            haptics.tap()
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("Cell value", selData!!.value))
                                            onAction(AppAction.ShowToast("Cell copied"))
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy cell", tint = colors.text, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (currentSheet.wasTruncated) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.accent.copy(alpha = 0.12f))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "Showing first ${currentSheet.rowCount} rows for smooth performance",
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.5.sp,
                                color = colors.accent
                            )
                        }
                    }

                    // ── Sticky Column Header Row (A, B, C...) ──
                    val rowHeaderW = (46f * textScale.coerceAtMost(1.2f)).dp
                    val headerH = (32f * textScale.coerceAtMost(1.2f)).dp
                    val gridBorder = colors.line.copy(alpha = (colors.lineAlpha * 1.4f).coerceIn(0.08f, 0.22f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.container)
                            .border(0.5.dp, gridBorder)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(rowHeaderW)
                                .height(headerH)
                                .background(colors.card)
                                .border(0.5.dp, gridBorder),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "#",
                                fontFamily = LocalAppFont.current,
                                fontSize = (11f * textScale).sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.muted
                            )
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(horizontalScrollState)
                        ) {
                            for (col in 0 until currentSheet.colCount) {
                                val colW = scaledColWidthsDp.getOrElse(col) { 100.dp }
                                val isColSelected = sel?.second == col
                                Box(
                                    modifier = Modifier
                                        .width(colW)
                                        .height(headerH)
                                        .background(if (isColSelected) colors.accent.copy(alpha = 0.18f) else colors.card)
                                        .border(0.5.dp, gridBorder),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = columnIndexToName(col),
                                        fontFamily = LocalAppFont.current,
                                        fontSize = (11.5f * textScale).sp,
                                        fontWeight = if (isColSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isColSelected) colors.accent else colors.muted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // ── Virtualized Vertical Grid Rows with Synchronized Horizontal Scroll ──
                    val rowHeightDp = (38f * textScale).dp
                    val (mergeAnchors, mergedSkipped) = mergeLookup

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(bottom = 110.dp)
                    ) {
                        items(
                            count = currentSheet.rowCount,
                            key = { r -> "${activeSheetIndex}_$r" }
                        ) { rowIdx ->
                            val isRowSelected = sel?.first == rowIdx
                            val rowStripeBg = if (rowIdx % 2 == 0) colors.bg else colors.container.copy(alpha = 0.55f)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeightDp)
                            ) {
                                // Sticky row index gutter
                                Box(
                                    modifier = Modifier
                                        .width(rowHeaderW)
                                        .fillMaxHeight()
                                        .background(if (isRowSelected) colors.accent.copy(alpha = 0.18f) else colors.card)
                                        .border(0.5.dp, gridBorder),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = (rowIdx + 1).toString(),
                                        fontFamily = LocalAppFont.current,
                                        fontSize = (11f * textScale).sp,
                                        fontWeight = if (isRowSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isRowSelected) colors.accent else colors.muted,
                                        maxLines = 1
                                    )
                                }

                                // Horizontally scrolled row cells
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .horizontalScroll(horizontalScrollState)
                                ) {
                                    var colIdx = 0
                                    while (colIdx < currentSheet.colCount) {
                                        val key = cellKey(rowIdx, colIdx)
                                        if (key in mergedSkipped) {
                                            // Keep horizontal alignment exact if spanned horizontally on an earlier row
                                            val anchor = findVerticalMergeAnchor(currentSheet, rowIdx, colIdx)
                                            if (anchor != null && anchor.startCol == colIdx) {
                                                val spanW = spanWidthDp(scaledColWidthsDp, anchor.startCol, anchor.endCol)
                                                Box(
                                                    modifier = Modifier
                                                        .width(spanW)
                                                        .fillMaxHeight()
                                                        .background(rowStripeBg)
                                                        .border(0.5.dp, gridBorder)
                                                )
                                                colIdx = anchor.endCol + 1
                                                continue
                                            }
                                            colIdx++
                                            continue
                                        }

                                        val merge = mergeAnchors[key]
                                        val endCol = (merge?.endCol ?: colIdx).coerceAtMost(currentSheet.colCount - 1)
                                        val cellWidth = spanWidthDp(scaledColWidthsDp, colIdx, endCol)
                                        val cell = currentSheet.getCell(rowIdx, colIdx)
                                        val isCellSelected = sel?.first == rowIdx && sel.second == colIdx
                                        val isSearchHit = key in searchMatchSet

                                        val customFill = cell?.fillArgb?.let { argb ->
                                            val raw = Color(argb)
                                            if (colors.isDark && raw.luminance() > 0.65f) {
                                                // Gently tone bright pastel Excel header fills in dark mode
                                                Color(argb).copy(alpha = 0.25f)
                                            } else {
                                                raw
                                            }
                                        }

                                        val cellBg = when {
                                            isCellSelected -> colors.accent.copy(alpha = 0.26f)
                                            isSearchHit -> ExpressiveTokens.OrionAmber.copy(alpha = 0.26f)
                                            customFill != null -> customFill
                                            else -> rowStripeBg
                                        }

                                        val cellTextColor = when {
                                            customFill != null && !colors.isDark && customFill.luminance() < 0.4f -> Color.White
                                            customFill != null && !colors.isDark -> Color(0xFF1A1B1E)
                                            else -> colors.text
                                        }

                                        val tappedRow = rowIdx
                                        val tappedCol = colIdx
                                        Box(
                                            modifier = Modifier
                                                .width(cellWidth)
                                                .fillMaxHeight()
                                                .background(cellBg)
                                                .border(
                                                    width = if (isCellSelected) 1.5.dp else 0.5.dp,
                                                    color = if (isCellSelected) colors.accent else gridBorder
                                                )
                                                .clickable {
                                                    haptics.tap()
                                                    selectedCell = tappedRow to tappedCol
                                                }
                                                .padding(horizontal = 8.dp),
                                            contentAlignment = if (cell?.isNumeric == true) Alignment.CenterEnd else Alignment.CenterStart
                                        ) {
                                            if (cell != null && cell.value.isNotEmpty()) {
                                                Text(
                                                    text = cell.value,
                                                    fontFamily = LocalAppFont.current,
                                                    fontSize = (13f * textScale).sp,
                                                    fontWeight = if (cell.isBold || rowIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = cellTextColor,
                                                    textAlign = if (cell.isNumeric) TextAlign.End else TextAlign.Start,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        colIdx = endCol + 1
                                    }
                                }
                            }
                        }
                    }
                }

                // ── Bottom Sheet Chrome ──
                Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                    SpreadsheetBottomSheet(
                        fileItem = fileItem,
                        sheet = currentSheet,
                        sheetCount = sheets.size,
                        isExpanded = isBottomExpanded,
                        onToggleExpand = { isBottomExpanded = !isBottomExpanded },
                        onAction = onAction,
                        context = context
                    )
                }
            }
        }
    }
}

@Composable
private fun SpreadsheetTopBar(
    fileItem: FileItem,
    sheet: SheetData,
    searchOpen: Boolean,
    textScale: Float,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onCycleZoom: () -> Unit,
    onToggleTheme: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.container.copy(alpha = 0.94f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .orionSpringClick(CircleShape) {
                    haptics.tap()
                    onBack()
                }
                .background(colors.card, CircleShape)
                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = colors.text,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = fileItem.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = LocalAppFont.current,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${sheet.name} · ${sheet.rowCount} rows × ${sheet.colCount} cols · ${(textScale * 100).toInt()}%",
                fontSize = 11.5.sp,
                fontFamily = LocalAppFont.current,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onToggleTheme) {
            Icon(
                imageVector = if (colors.isDark) Icons.Filled.DarkMode else Icons.Outlined.DarkMode,
                contentDescription = if (colors.isDark) "Switch to Light Mode" else "Switch to Dark Mode",
                tint = if (colors.isDark) colors.accent else colors.text
            )
        }

        IconButton(onClick = onCycleZoom) {
            Icon(
                imageVector = Icons.Outlined.FormatSize,
                contentDescription = "Cycle text size",
                tint = if (textScale != 1.0f) colors.accent else colors.text
            )
        }

        IconButton(onClick = onToggleSearch) {
            Icon(
                imageVector = if (searchOpen) Icons.Default.Close else Icons.Outlined.Search,
                contentDescription = "Search sheet",
                tint = if (searchOpen) colors.accent else colors.text
            )
        }
    }
}

@Composable
private fun SpreadsheetBottomSheet(
    fileItem: FileItem,
    sheet: SheetData,
    sheetCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onAction: (AppAction) -> Unit,
    context: Context
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "sheet_chevron"
    )
    val ext = fileItem.name.substringAfterLast('.', "").uppercase(Locale.getDefault())

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                ambientColor = Color.Transparent,
                spotColor = colors.shadow.copy(alpha = 0.25f)
            )
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(colors.container.copy(alpha = 0.96f))
            .border(
                1.dp,
                colors.line.copy(alpha = colors.lineAlpha),
                RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            )
            .animateContentSize(animationSpec = tween(220, easing = FastOutSlowInEasing))
            .navigationBarsPadding()
            .padding(top = 8.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .padding(bottom = 6.dp)
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.muted.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    haptics.tap()
                    onToggleExpand()
                }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SheetActionPill(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    onClick = {
                        runCatching {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(fileItem.path))
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = getMimeTypeForFile(fileItem.name)
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Spreadsheet"))
                        }
                    }
                )
                SheetActionPill(
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    label = "Open With",
                    onClick = {
                        openFileInExternalApp(context, fileItem, getMimeTypeForFile(fileItem.name)) { msg ->
                            onAction(AppAction.ShowToast(msg))
                        }
                    }
                )
                val isFav = fileItem.isPinned
                SheetActionPill(
                    icon = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    label = if (isFav) "Unfav" else "Fav",
                    isHighlight = isFav,
                    onClick = { onAction(AppAction.TogglePin(fileItem.path)) }
                )
                SheetActionPill(
                    icon = Icons.Outlined.ContentCopy,
                    label = "Copy Path",
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("File Path", fileItem.path))
                        onAction(AppAction.ShowToast("Path copied"))
                    }
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .orionSpringClick(CircleShape) {
                        haptics.tap()
                        onToggleExpand()
                    }
                    .background(colors.card, CircleShape)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = if (isExpanded) "Hide details" else "Show details",
                    tint = colors.text,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation)
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(150))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${fileItem.size} · $ext · $sheetCount sheet(s) · ${sheet.rowCount} rows × ${sheet.colCount} cols",
                    fontSize = 12.sp,
                    fontFamily = LocalAppFont.current,
                    color = colors.muted
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.card)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Location", fontSize = 11.5.sp, color = colors.muted, fontFamily = LocalAppFont.current)
                    Text(fileItem.path, fontSize = 12.5.sp, color = colors.text, fontFamily = LocalAppFont.current)
                }
            }
        }
    }
}

@Composable
private fun SheetActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isHighlight: Boolean = false,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    Row(
        modifier = Modifier
            .height(38.dp)
            .orionSpringClick(CircleShape) {
                haptics.tap()
                onClick()
            }
            .background(if (isHighlight) colors.accent else colors.card, CircleShape)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isHighlight) colors.ink else colors.text,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            fontFamily = LocalAppFont.current,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (isHighlight) colors.ink else colors.text,
            maxLines = 1
        )
    }
}

@Composable
private fun SpreadsheetErrorView(
    fileName: String,
    error: String,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .orionSpringClick(CircleShape) {
                    haptics.tap()
                    onBack()
                }
                .background(colors.card, CircleShape)
                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = colors.text, modifier = Modifier.size(20.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            OrionTonalIcon(
                icon = Icons.Outlined.TableChart,
                accent = ExpressiveTokens.OrionGreen,
                size = 72.dp,
                shape = OrionShapes.Cookie9Shape
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Couldn't open spreadsheet",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = LocalAppFont.current,
                color = colors.text
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "$fileName\n$error",
                fontSize = 13.sp,
                fontFamily = LocalAppFont.current,
                color = colors.muted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(22.dp))
            Button(
                onClick = {
                    haptics.tap()
                    onOpenExternal()
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open in External App", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun computeColumnWidthsDp(sheet: SheetData): List<Float> {
    val widths = FloatArray(sheet.colCount) { col ->
        val hint = sheet.columnWidthsChars[col]
        if (hint != null) (hint * 7.8f + 16f).coerceIn(76f, 220f) else 86f
    }
    // Sample first 150 rows to auto-size columns comfortably
    val sampleRows = min(sheet.rowCount, 150)
    for (r in 0 until sampleRows) {
        for (c in 0 until sheet.colCount) {
            val v = sheet.getCell(r, c)?.value ?: continue
            val estimated = (v.length.coerceAtMost(32) * 8.2f + 22f).coerceIn(76f, 240f)
            if (estimated > widths[c]) widths[c] = estimated
        }
    }
    return widths.toList()
}

private fun spanWidthDp(colWidths: List<Dp>, startCol: Int, endCol: Int): Dp {
    var total = 0.dp
    for (c in startCol..endCol.coerceAtMost(colWidths.lastIndex)) {
        total += colWidths[c]
    }
    return if (total > 0.dp) total else 90.dp
}

private fun findVerticalMergeAnchor(sheet: SheetData, row: Int, col: Int): MergedCellRegion? {
    for (m in sheet.mergedRegions) {
        if (row in m.startRow..m.endRow && col in m.startCol..m.endCol) return m
    }
    return null
}
