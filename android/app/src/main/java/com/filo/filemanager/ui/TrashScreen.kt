package com.filo.filemanager.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.filo.filemanager.*
import com.filo.filemanager.R
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    state: AppState,
    onAction: (AppAction) -> Unit,
    onClose: () -> Unit
) {
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    var showSettings by remember { mutableStateOf(false) }
    var fileToDeleteForever by remember { mutableStateOf<FileItem?>(null) }
    var showEmptyBinConfirm by remember { mutableStateOf(false) }
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current

    BackHandler(enabled = true) {
        onClose()
    }

    LaunchedEffect(Unit) {
        if (state.trashFiles.isEmpty()) {
            onAction(AppAction.RefreshTrash)
        }
    }

    val count = state.trashFiles.size
    val countText = pluralStringResource(R.plurals.items_count, count, count)
    val retentionSubtitle = if (state.isRecycleBinEnabled) {
        "$countText · auto-clear ${state.recycleBinRetentionValue} ${state.recycleBinRetentionUnit.lowercase()}"
    } else {
        "$countText · recycle bin disabled"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .navigationBarsPadding()
    ) {
        OrionTopBar(
            title = stringResource(R.string.trash_title),
            subtitle = retentionSubtitle,
            onBack = onClose,
            actions = {
                OrionFilterIconButton(
                    icon = if (state.isListMode) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
                    contentDescription = stringResource(R.string.common_toggle_view),
                    onClick = {
                        haptics.tap()
                        onAction(AppAction.ToggleViewMode)
                    }
                )
                OrionFilterIconButton(
                    icon = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.trash_bin_settings),
                    onClick = {
                        haptics.tap()
                        showSettings = true
                    }
                )
            }
        )

        if (state.trashFiles.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OrionChoicePill(
                    selected = false,
                    label = stringResource(R.string.trash_restore_all),
                    icon = Icons.Outlined.Restore,
                    onClick = {
                        haptics.tap()
                        val allFiles = state.trashFiles.mapNotNull { it.encodedTrashName }
                        onAction(AppAction.RestoreTrashFiles(allFiles))
                    }
                )
                OrionChoicePill(
                    selected = true,
                    label = stringResource(R.string.trash_empty_bin),
                    icon = Icons.Outlined.DeleteForever,
                    onClick = {
                        haptics.tap()
                        showEmptyBinConfirm = true
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            when {
                state.trashIsLoading -> {
                    OrionListSkeleton(rows = 6)
                }
                state.trashFiles.isEmpty() -> {
                    OrionEmptyState(
                        icon = Icons.Outlined.DeleteSweep,
                        title = stringResource(R.string.bin_is_empty),
                        body = if (state.isRecycleBinEnabled) {
                            stringResource(R.string.trash_retention_hint, state.recycleBinRetentionValue.toString(), state.recycleBinRetentionUnit.lowercase())
                        } else {
                            "Recycle bin is currently disabled in bin settings."
                        },
                        accent = ExpressiveColors.OrionRose
                    )
                }
                else -> {
                    AnimatedContent(
                        targetState = state.isListMode,
                        transitionSpec = {
                            if (reduced) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                fadeIn(ExpressiveMotion.FastTween) togetherWith fadeOut(ExpressiveMotion.FadeTween)
                            }
                        },
                        label = "trash_list_grid_toggle"
                    ) { isListMode ->
                        if (isListMode) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                contentPadding = PaddingValues(bottom = 28.dp)
                            ) {
                                itemsIndexed(
                                    items = state.trashFiles,
                                    key = { index, file -> file.encodedTrashName?.let { "${it}_$index" } ?: "${file.id}_$index" },
                                    contentType = { _, _ -> "trash_row" }
                                ) { index, file ->
                                    TrashListRow(
                                        file = file,
                                        index = index,
                                        totalCount = state.trashFiles.size,
                                        onRestore = {
                                            file.encodedTrashName?.let {
                                                onAction(AppAction.RestoreTrashFiles(listOf(it)))
                                            }
                                        },
                                        onDeleteForever = {
                                            fileToDeleteForever = file
                                        }
                                    )
                                }
                            }
                        } else {
                            val columns = state.gridColumns.coerceIn(2, 4)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 28.dp)
                            ) {
                                itemsIndexed(
                                    items = state.trashFiles,
                                    key = { index, file -> file.encodedTrashName?.let { "${it}_$index" } ?: "${file.id}_$index" },
                                    contentType = { _, _ -> "trash_grid" }
                                ) { _, file ->
                                    TrashGridCard(
                                        file = file,
                                        onRestore = {
                                            file.encodedTrashName?.let {
                                                onAction(AppAction.RestoreTrashFiles(listOf(it)))
                                            }
                                        },
                                        onDeleteForever = {
                                            fileToDeleteForever = file
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (fileToDeleteForever != null) {
        val file = fileToDeleteForever!!
        ExpressiveConfirmationSheet(
            title = stringResource(R.string.trash_delete_title),
            subtitle = stringResource(R.string.trash_delete_msg, file.name),
            confirmLabel = "Delete",
            cancelLabel = stringResource(R.string.cancel),
            onConfirm = {
                haptics.delete()
                val encoded = file.encodedTrashName
                fileToDeleteForever = null
                if (encoded != null) {
                    onAction(AppAction.PermanentlyDeleteTrashFiles(listOf(encoded)))
                }
            },
            onDismissRequest = { fileToDeleteForever = null }
        )
    }

    if (showEmptyBinConfirm) {
        ExpressiveConfirmationSheet(
            title = stringResource(R.string.trash_empty_title),
            subtitle = stringResource(R.string.trash_empty_msg, countText),
            confirmLabel = stringResource(R.string.trash_empty_bin),
            cancelLabel = stringResource(R.string.cancel),
            onConfirm = {
                haptics.delete()
                showEmptyBinConfirm = false
                val allFiles = state.trashFiles.mapNotNull { it.encodedTrashName }
                onAction(AppAction.PermanentlyDeleteTrashFiles(allFiles))
            },
            onDismissRequest = { showEmptyBinConfirm = false }
        )
    }

    if (showSettings) {
        var isEnabled by remember { mutableStateOf(state.isRecycleBinEnabled) }
        var retentionValue by remember { mutableStateOf(state.recycleBinRetentionValue.toString()) }
        val retentionUnit = state.recycleBinRetentionUnit

        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = colors.container,
            shape = RoundedCornerShape(28.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OrionTonalIcon(
                        icon = Icons.Outlined.DeleteSweep,
                        accent = ExpressiveColors.OrionRose,
                        size = 40.dp
                    )
                    Text(
                        text = stringResource(R.string.trash_bin_settings),
                        fontFamily = LocalAppFont.current,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.card)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.trash_enable),
                                fontFamily = LocalAppFont.current,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.text
                            )
                            Text(
                                text = stringResource(R.string.trash_enable_sub),
                                fontFamily = LocalAppFont.current,
                                fontSize = 12.sp,
                                color = colors.muted
                            )
                        }
                        ExpressiveSwitch(checked = isEnabled, onCheckedChange = { isEnabled = it })
                    }

                    if (isEnabled) {
                        OutlinedTextField(
                            value = retentionValue,
                            onValueChange = { if (it.isEmpty() || it.all { c -> c.isDigit() }) retentionValue = it },
                            label = { Text(stringResource(R.string.trash_days_to_keep), fontFamily = LocalAppFont.current) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSettings = false
                        val valueInt = retentionValue.toIntOrNull() ?: 7
                        onAction(AppAction.SetRecycleBinSettings(isEnabled, valueInt, retentionUnit))
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                ) {
                    Text(stringResource(R.string.save_action), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }, shape = CircleShape) {
                    Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
                }
            }
        )
    }
}

@Composable
private fun TrashListRow(
    file: FileItem,
    index: Int,
    totalCount: Int,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val rowShape = orionSegmentedShape(index, totalCount, outerRadius = 22.dp, innerRadius = 6.dp)
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .orionSpringClick(rowShape) { menuExpanded = true }
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.7f), rowShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OrionTonalIcon(
            icon = Icons.Outlined.Delete,
            accent = ExpressiveColors.OrionRose,
            size = 44.dp
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                fontFamily = LocalAppFont.current,
                fontSize = 14.5.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val dateStr = DateFormat.format("MMM d", file.lastModified)
            Text(
                text = stringResource(R.string.trash_item_meta, file.size, dateStr),
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.home_options),
                    tint = colors.muted
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = colors.container,
                shape = RoundedCornerShape(18.dp)
            ) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Outlined.Restore, contentDescription = null, tint = colors.text) },
                    text = { Text(stringResource(R.string.vault_restore), fontFamily = LocalAppFont.current, color = colors.text) },
                    onClick = {
                        menuExpanded = false
                        onRestore()
                    }
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Outlined.DeleteForever, contentDescription = null, tint = ExpressiveColors.OrionRose) },
                    text = { Text(stringResource(R.string.vault_delete_forever), fontFamily = LocalAppFont.current, color = ExpressiveColors.OrionRose) },
                    onClick = {
                        menuExpanded = false
                        onDeleteForever()
                    }
                )
            }
        }
    }
}

@Composable
private fun TrashGridCard(
    file: FileItem,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .orionSpringClick(cardShape) { menuExpanded = true }
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), cardShape)
            .padding(10.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.card)
            ) {
                val isMedia = file.name.endsWith(".jpg", true) || file.name.endsWith(".png", true) || file.name.endsWith(".mp4", true)
                if (isMedia && file.path.isNotEmpty()) {
                    AsyncImage(
                        model = File(file.path),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        OrionTonalIcon(
                            icon = Icons.AutoMirrored.Outlined.InsertDriveFile,
                            accent = ExpressiveColors.OrionRose,
                            size = 44.dp
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(30.dp)
                        .orionSpringClick(CircleShape) { menuExpanded = true }
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.home_options),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = colors.container,
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.vault_restore), fontFamily = LocalAppFont.current, color = colors.text) },
                            onClick = { onRestore(); menuExpanded = false }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.vault_delete_forever), fontFamily = LocalAppFont.current, color = ExpressiveColors.OrionRose) },
                            onClick = { onDeleteForever(); menuExpanded = false }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = file.name,
                fontFamily = LocalAppFont.current,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            val (pillBg, pillFg) = orionTonal(ExpressiveColors.OrionAmber)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBg)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = file.size,
                        fontFamily = LocalAppFont.current,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = pillFg
                    )
                }

                Text(
                    text = DateFormat.format("MMM d", file.lastModified).toString(),
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.sp,
                    color = colors.muted
                )
            }
        }
    }
}
