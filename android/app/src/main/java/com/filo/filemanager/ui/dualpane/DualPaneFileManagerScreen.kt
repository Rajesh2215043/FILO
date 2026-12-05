package com.filo.filemanager.ui.dualpane

import androidx.compose.foundation.ExperimentalFoundationApi
import com.filo.filemanager.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppState
import com.filo.filemanager.DualPaneMode
import com.filo.filemanager.FileItem
import com.filo.filemanager.PaneSide
import com.filo.filemanager.data.core.ConflictResolution
import com.filo.filemanager.data.core.TransferMode
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.OrionEmptyState
import com.filo.filemanager.ui.expressive.OrionListSkeleton
import com.filo.filemanager.ui.expressive.OrionShapes
import com.filo.filemanager.ui.expressive.orionSegmentedShape
import com.filo.filemanager.ui.expressive.orionTonal
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlin.math.roundToInt

private data class PendingDrop(val file: FileItem, val sourceSide: PaneSide, val destSide: PaneSide)

private fun suggestNonConflictingName(originalName: String, existingNames: Set<String>): String {
    val dotIndex = originalName.lastIndexOf('.')
    val base = if (dotIndex > 0) originalName.substring(0, dotIndex) else originalName
    val ext = if (dotIndex > 0) originalName.substring(dotIndex) else ""
    var counter = 1
    var candidate: String
    do {
        candidate = "$base ($counter)$ext"
        counter++
    } while (existingNames.contains(candidate))
    return candidate
}

private fun proceedOrConflict(
    drop: PendingDrop,
    mode: TransferMode,
    existingNames: Set<String>,
    onDropFile: (PaneSide, FileItem, PaneSide, TransferMode, ConflictResolution?) -> Unit,
    showConflict: (Pair<PendingDrop, TransferMode>) -> Unit
) {
    if (existingNames.contains(drop.file.name)) {
        showConflict(drop to mode)
    } else {
        onDropFile(drop.sourceSide, drop.file, drop.destSide, mode, null)
    }
}

@Composable
fun DualPaneFileManagerScreen(
    state: AppState,
    mode: DualPaneMode,
    onNavigate: (PaneSide, path: String, name: String?) -> Unit,
    onBack: (PaneSide) -> Unit,
    onSetActivePane: (PaneSide) -> Unit,
    onOpenFile: (PaneSide, FileItem) -> Unit,
    onDropFile: (sourceSide: PaneSide, file: FileItem, destinationSide: PaneSide, mode: TransferMode, conflictResolution: ConflictResolution?) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    var dragFile by remember { mutableStateOf<FileItem?>(null) }
    var dragSourceSide by remember { mutableStateOf<PaneSide?>(null) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    var leftPaneBounds by remember { mutableStateOf<Rect?>(null) }
    var rightPaneBounds by remember { mutableStateOf<Rect?>(null) }

    var pendingDrop by remember { mutableStateOf<PendingDrop?>(null) }
    var pendingConflict by remember { mutableStateOf<Pair<PendingDrop, TransferMode>?>(null) }

    var splitFraction by remember { mutableStateOf(0.5f) }
    var containerSizePx by remember { mutableStateOf(0f) }

    fun endDrag() {
        val file = dragFile
        val sourceSide = dragSourceSide
        if (file != null && sourceSide != null) {
            val destBounds = if (sourceSide == PaneSide.LEFT) rightPaneBounds else leftPaneBounds
            val destSide = if (sourceSide == PaneSide.LEFT) PaneSide.RIGHT else PaneSide.LEFT
            if (destBounds != null && destBounds.contains(dragPosition)) {
                pendingDrop = PendingDrop(file, sourceSide, destSide)
            }
        }
        dragFile = null
        dragSourceSide = null
    }

    fun destinationFileNames(destSide: PaneSide): Set<String> {
        return if (destSide == PaneSide.LEFT) state.files.map { it.name }.toSet()
        else state.secondPaneState.files.map { it.name }.toSet()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bg)
    ) {
        if (mode == DualPaneMode.STACKED) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .onGloballyPositioned { containerSizePx = it.size.height.toFloat() }
            ) {
                FilePane(
                    title = state.currentFolderName ?: "Home",
                    files = state.files,
                    isLoading = state.isLoading,
                    isActive = state.activePaneSide == PaneSide.LEFT,
                    canGoBack = state.driveFolderStack.isNotEmpty() || state.location != "home",
                    isDropTarget = dragSourceSide == PaneSide.RIGHT && dragFile != null &&
                        leftPaneBounds?.contains(dragPosition) == true,
                    onFileClick = { file ->
                        onSetActivePane(PaneSide.LEFT)
                        if (file.type == "folder") onNavigate(PaneSide.LEFT, file.path, file.name)
                        else onOpenFile(PaneSide.LEFT, file)
                    },
                    onBackClick = { onBack(PaneSide.LEFT) },
                    onPaneClick = { onSetActivePane(PaneSide.LEFT) },
                    onDragArm = { file, rootOffset ->
                        dragFile = file
                        dragSourceSide = PaneSide.LEFT
                        dragPosition = rootOffset
                    },
                    onDragMove = { rootOffset -> dragPosition = rootOffset },
                    onDragEnd = { endDrag() },
                    modifier = Modifier
                        .weight(splitFraction)
                        .onGloballyPositioned { leftPaneBounds = it.boundsInRoot() }
                )

                // Draggable resize bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                if (containerSizePx > 0f) {
                                    val deltaFraction = dragAmount.y / containerSizePx
                                    splitFraction = (splitFraction + deltaFraction).coerceIn(0.2f, 0.8f)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .height(4.dp)
                            .width(42.dp)
                            .clip(CircleShape)
                            .background(colors.muted.copy(alpha = 0.4f))
                    )
                }

                FilePane(
                    title = state.secondPaneState.currentFolderName ?: "Home",
                    files = state.secondPaneState.files,
                    isLoading = state.secondPaneState.isLoading,
                    isActive = state.activePaneSide == PaneSide.RIGHT,
                    canGoBack = state.secondPaneState.folderStack.isNotEmpty() || state.secondPaneState.location != "home",
                    isDropTarget = dragSourceSide == PaneSide.LEFT && dragFile != null &&
                        rightPaneBounds?.contains(dragPosition) == true,
                    onFileClick = { file ->
                        onSetActivePane(PaneSide.RIGHT)
                        if (file.type == "folder") onNavigate(PaneSide.RIGHT, file.path, file.name)
                        else onOpenFile(PaneSide.RIGHT, file)
                    },
                    onBackClick = { onBack(PaneSide.RIGHT) },
                    onPaneClick = { onSetActivePane(PaneSide.RIGHT) },
                    onDragArm = { file, rootOffset ->
                        dragFile = file
                        dragSourceSide = PaneSide.RIGHT
                        dragPosition = rootOffset
                    },
                    onDragMove = { rootOffset -> dragPosition = rootOffset },
                    onDragEnd = { endDrag() },
                    modifier = Modifier
                        .weight(1f - splitFraction)
                        .onGloballyPositioned { rightPaneBounds = it.boundsInRoot() }
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .onGloballyPositioned { containerSizePx = it.size.width.toFloat() }
            ) {
                FilePane(
                    title = state.currentFolderName ?: "Home",
                    files = state.files,
                    isLoading = state.isLoading,
                    isActive = state.activePaneSide == PaneSide.LEFT,
                    canGoBack = state.driveFolderStack.isNotEmpty() || state.location != "home",
                    isDropTarget = dragSourceSide == PaneSide.RIGHT && dragFile != null &&
                        leftPaneBounds?.contains(dragPosition) == true,
                    onFileClick = { file ->
                        onSetActivePane(PaneSide.LEFT)
                        if (file.type == "folder") onNavigate(PaneSide.LEFT, file.path, file.name)
                        else onOpenFile(PaneSide.LEFT, file)
                    },
                    onBackClick = { onBack(PaneSide.LEFT) },
                    onPaneClick = { onSetActivePane(PaneSide.LEFT) },
                    onDragArm = { file, rootOffset ->
                        dragFile = file
                        dragSourceSide = PaneSide.LEFT
                        dragPosition = rootOffset
                    },
                    onDragMove = { rootOffset -> dragPosition = rootOffset },
                    onDragEnd = { endDrag() },
                    modifier = Modifier
                        .weight(splitFraction)
                        .onGloballyPositioned { leftPaneBounds = it.boundsInRoot() }
                )

                // Draggable resize bar
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(18.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                if (containerSizePx > 0f) {
                                    val deltaFraction = dragAmount.x / containerSizePx
                                    splitFraction = (splitFraction + deltaFraction).coerceIn(0.2f, 0.8f)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(colors.muted.copy(alpha = 0.4f))
                    )
                }

                FilePane(
                    title = state.secondPaneState.currentFolderName ?: "Home",
                    files = state.secondPaneState.files,
                    isLoading = state.secondPaneState.isLoading,
                    isActive = state.activePaneSide == PaneSide.RIGHT,
                    canGoBack = state.secondPaneState.folderStack.isNotEmpty() || state.secondPaneState.location != "home",
                    isDropTarget = dragSourceSide == PaneSide.LEFT && dragFile != null &&
                        rightPaneBounds?.contains(dragPosition) == true,
                    onFileClick = { file ->
                        onSetActivePane(PaneSide.RIGHT)
                        if (file.type == "folder") onNavigate(PaneSide.RIGHT, file.path, file.name)
                        else onOpenFile(PaneSide.RIGHT, file)
                    },
                    onBackClick = { onBack(PaneSide.RIGHT) },
                    onPaneClick = { onSetActivePane(PaneSide.RIGHT) },
                    onDragArm = { file, rootOffset ->
                        dragFile = file
                        dragSourceSide = PaneSide.RIGHT
                        dragPosition = rootOffset
                    },
                    onDragMove = { rootOffset -> dragPosition = rootOffset },
                    onDragEnd = { endDrag() },
                    modifier = Modifier
                        .weight(1f - splitFraction)
                        .onGloballyPositioned { rightPaneBounds = it.boundsInRoot() }
                )
            }
        }

        // Floating drag pill preview
        dragFile?.let { file ->
            val semantic = toneColorFor(file)
            val (bg, fg) = orionTonal(semantic)
            val iconVector = fileIconFor(file.type)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset { IntOffset(dragPosition.x.roundToInt() - 60, dragPosition.y.roundToInt() - 24) }
                    .clip(CircleShape)
                    .background(colors.container)
                    .border(1.5.dp, colors.accent, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(bg, OrionShapes.Cookie6Shape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = file.name,
                    color = colors.text,
                    maxLines = 1,
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp
                )
            }
        }
    }

    pendingDrop?.let { drop ->
        AlertDialog(
            onDismissRequest = { pendingDrop = null },
            containerColor = colors.container,
            shape = RoundedCornerShape(28.dp),
            title = {
                Text(
                    stringResource(R.string.dp_move_title, drop.file.name),
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )
            },
            text = {
                Text(
                    stringResource(R.string.dp_move_msg),
                    fontFamily = LocalAppFont.current,
                    color = colors.muted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDrop = null
                        proceedOrConflict(drop, TransferMode.MOVE, destinationFileNames(drop.destSide), onDropFile) { pendingConflict = it }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                ) { Text(stringResource(R.string.dp_move), fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { pendingDrop = null }) {
                        Text(stringResource(R.string.cancel), color = colors.muted)
                    }
                    OutlinedButton(
                        onClick = {
                            pendingDrop = null
                            proceedOrConflict(drop, TransferMode.COPY, destinationFileNames(drop.destSide), onDropFile) { pendingConflict = it }
                        },
                        shape = CircleShape
                    ) { Text(stringResource(R.string.copy_action), color = colors.text) }
                }
            }
        )
    }

    pendingConflict?.let { (drop, mode) ->
        val existingNames = destinationFileNames(drop.destSide)
        val suggestedName = remember(drop) { suggestNonConflictingName(drop.file.name, existingNames) }
        AlertDialog(
            onDismissRequest = { pendingConflict = null },
            containerColor = colors.container,
            shape = RoundedCornerShape(28.dp),
            title = {
                Text(
                    stringResource(R.string.dp_exists_title, drop.file.name),
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )
            },
            text = {
                Text(
                    stringResource(R.string.dp_exists_msg),
                    fontFamily = LocalAppFont.current,
                    color = colors.muted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConflict = null
                        onDropFile(drop.sourceSide, drop.file, drop.destSide, mode, ConflictResolution.Overwrite)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                ) { Text(stringResource(R.string.dlg_overwrite), fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { pendingConflict = null }) {
                        Text(stringResource(R.string.dlg_skip), color = colors.muted)
                    }
                    OutlinedButton(
                        onClick = {
                            pendingConflict = null
                            onDropFile(drop.sourceSide, drop.file, drop.destSide, mode, ConflictResolution.Rename(suggestedName))
                        },
                        shape = CircleShape
                    ) { Text(stringResource(R.string.rename_action), color = colors.text) }
                }
            }
        )
    }
}

@Composable
private fun FilePane(
    title: String,
    files: List<FileItem>,
    isLoading: Boolean,
    isActive: Boolean,
    canGoBack: Boolean,
    isDropTarget: Boolean,
    onFileClick: (FileItem) -> Unit,
    onBackClick: () -> Unit,
    onPaneClick: () -> Unit,
    onDragArm: (FileItem, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val paneShape = RoundedCornerShape(24.dp)
    val borderColor = when {
        isDropTarget -> ExpressiveTokens.OrionGreen
        isActive -> colors.accent.copy(alpha = 0.7f)
        else -> colors.line.copy(alpha = colors.lineAlpha)
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(paneShape)
            .background(colors.container.copy(alpha = 0.65f))
            .border(if (isDropTarget || isActive) 1.5.dp else 1.dp, borderColor, paneShape)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { onPaneClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (isActive) colors.card else Color.Transparent)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canGoBack) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.insetCard)
                        .clickable(onClick = onBackClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                        tint = colors.text,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isActive) colors.accent else colors.muted.copy(alpha = 0.4f))
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${files.size}",
                fontFamily = LocalAppFont.current,
                fontSize = 11.sp,
                color = colors.muted
            )
        }

        HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha))

        Box(modifier = Modifier.fillMaxSize()) {
            if (isLoading) {
                OrionListSkeleton(rows = 5, modifier = Modifier.padding(top = 4.dp))
            } else if (files.isEmpty()) {
                OrionEmptyState(
                    icon = Icons.Outlined.FolderOpen,
                    title = stringResource(R.string.common_empty_folder),
                    accent = ExpressiveTokens.OrionBlue
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(files, key = { _, f -> f.id }, contentType = { _, _ -> "dual_row" }) { idx, file ->
                        DraggableFileRow(
                            file = file,
                            index = idx,
                            totalCount = files.size,
                            onOpen = { onFileClick(file) },
                            onDragArm = { offset -> onDragArm(file, offset) },
                            onDragMove = onDragMove,
                            onDragEnd = onDragEnd
                        )
                    }
                }
            }
        }
    }
}

private fun fileIconFor(type: String): ImageVector = when (type) {
    "folder" -> Icons.Outlined.Folder
    "image" -> Icons.Outlined.Image
    "video" -> Icons.Outlined.OndemandVideo
    "audio" -> Icons.Outlined.AudioFile
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

private fun toneColorFor(file: FileItem): Color {
    return ExpressiveTokens.categorySemantic(file.type)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactFileRow(
    file: FileItem,
    index: Int,
    totalCount: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val shape = orionSegmentedShape(index, totalCount, outerRadius = 18.dp, innerRadius = 6.dp)
    val semantic = toneColorFor(file)
    val (badgeBg, badgeFg) = orionTonal(semantic)
    val metaText = if (file.type == "folder") file.size.ifBlank { "Folder" } else file.size

    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.card)
            .border(0.5.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(badgeBg, OrionShapes.Cookie6Shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = fileIconFor(file.type),
                contentDescription = null,
                tint = badgeFg,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                fontFamily = LocalAppFont.current,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (metaText.isNotBlank()) {
                Text(
                    text = metaText,
                    fontFamily = LocalAppFont.current,
                    fontSize = 10.5.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DraggableFileRow(
    file: FileItem,
    index: Int,
    totalCount: Int,
    onOpen: () -> Unit,
    onDragArm: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    var rowRootPosition by remember { mutableStateOf(Offset.Zero) }
    var lastPointerOffset by remember { mutableStateOf(Offset.Zero) }
    var isArmed by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .onGloballyPositioned { rowRootPosition = it.positionInRoot() }
            .pointerInput(file.id) {
                awaitEachGesture {
                    isArmed = false
                    val down = awaitFirstDown(pass = PointerEventPass.Initial)
                    lastPointerOffset = down.position
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (isArmed) onDragEnd()
                            isArmed = false
                            break
                        }
                        lastPointerOffset = change.position
                        if (isArmed) {
                            onDragMove(rowRootPosition + lastPointerOffset)
                        }
                    }
                }
            }
    ) {
        CompactFileRow(
            file = file,
            index = index,
            totalCount = totalCount,
            onClick = onOpen,
            onLongClick = {
                isArmed = true
                onDragArm(rowRootPosition + lastPointerOffset)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
