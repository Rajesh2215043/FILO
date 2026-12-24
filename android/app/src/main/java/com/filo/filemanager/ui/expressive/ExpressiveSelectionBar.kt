package com.filo.filemanager.ui.expressive

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.ui.theme.LocalAppFont

private enum class SelectionBarMode {
    ACTIONS,
    RENAME,
    CONFIRM_DELETE
}

/**
 * Single-window Orion-styled expressive selection action bar.
 * All selection actions (Share, Rename / Batch Rename, Copy, Cut, Vault, Delete)
 * happen inline inside this same container—never opening a second popup
 * sheet or dialog window.
 */
@Composable
fun ExpressiveSelectionBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
    onBatchRename: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    selectedItems: List<FileItem> = emptyList(),
    onRenameSingle: ((path: String, newName: String) -> Unit)? = null,
    onBatchRenameSubmit: ((baseName: String, extension: String, padding: Int, startNumber: Int, isPrefix: Boolean, style: String) -> Unit)? = null,
    isRecycleBinEnabled: Boolean = true,
    isDriveLocation: Boolean = false,
    onMoveToVault: (() -> Unit)? = null,
    onInstallApks: (() -> Unit)? = null,
    isSingleApk: Boolean = false,
    onPaste: (() -> Unit)? = null,
    onExportImagesAsPdf: (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current

    var barMode by remember { mutableStateOf(SelectionBarMode.ACTIONS) }
    var lastCount by remember { mutableIntStateOf(selectedCount) }

    if (selectedCount > 0) {
        lastCount = selectedCount
    }

    val displayCount = if (selectedCount > 0) selectedCount else lastCount

    LaunchedEffect(selectedCount) {
        if (selectedCount <= 0) {
            barMode = SelectionBarMode.ACTIONS
        }
    }

    BackHandler(enabled = selectedCount > 0) {
        if (barMode != SelectionBarMode.ACTIONS) {
            barMode = SelectionBarMode.ACTIONS
        } else {
            onClearSelection()
        }
    }

    val reduced = LocalReducedMotion.current
    val shape = RoundedCornerShape(28.dp)
    val isCompactActions = barMode == SelectionBarMode.ACTIONS
    val hPad by animateDpAsState(
        targetValue = if (isCompactActions) 10.dp else 14.dp,
        animationSpec = if (reduced) snap() else ExpressiveMotion.FastDpTween,
        label = "selection_bar_hpad"
    )
    val vPad by animateDpAsState(
        targetValue = if (isCompactActions) 8.dp else 12.dp,
        animationSpec = if (reduced) snap() else ExpressiveMotion.FastDpTween,
        label = "selection_bar_vpad"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .shadow(
                elevation = 16.dp,
                shape = shape,
                ambientColor = Color.Transparent,
                spotColor = colors.shadow.copy(alpha = 0.34f)
            )
            .clip(shape)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 1.2f), shape)
            .padding(horizontal = hPad, vertical = vPad)
    ) {
        AnimatedContent(
            targetState = barMode,
            transitionSpec = {
                val transform = if (reduced) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    fadeIn(ExpressiveMotion.ExpandFadeIn) togetherWith fadeOut(ExpressiveMotion.CollapseFadeOut)
                }
                transform using SizeTransform(clip = false) { _, _ ->
                    if (reduced) snap() else ExpressiveMotion.ExpandSizeTween
                }
            },
            label = "selection_bar_mode"
        ) { mode ->
            when (mode) {
                SelectionBarMode.ACTIONS -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .orionSpringClick(CircleShape) {
                                    haptics.tap()
                                    onClearSelection()
                                }
                                .background(colors.card, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.sel_clear_selection),
                                tint = colors.text,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .widthIn(min = 30.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = displayCount.toString(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = LocalAppFont.current,
                                color = colors.ink,
                                maxLines = 1
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .orionSpringClick(CircleShape) {
                                    haptics.tap()
                                    onSelectAll()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SelectAll,
                                contentDescription = stringResource(R.string.select_all),
                                tint = colors.muted,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .width(1.dp)
                                .height(22.dp)
                                .background(colors.line.copy(alpha = colors.lineAlpha * 1.4f))
                        )

                        // Horizontally scrollable icons-only nav bar in exact requested order:
                        // Share, Rename, Copy, Cut, Hide, Delete (+ optional Paste / Install)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SelectionIconOnlyButton(
                                icon = Icons.Outlined.Share,
                                contentDescription = stringResource(R.string.share),
                                onClick = onShare
                            )

                            SelectionIconOnlyButton(
                                icon = Icons.Outlined.Edit,
                                contentDescription = if (displayCount == 1) "Rename" else stringResource(R.string.batch_rename),
                                onClick = {
                                    if (selectedItems.isNotEmpty() &&
                                        ((selectedItems.size == 1 && onRenameSingle != null) ||
                                         (selectedItems.size > 1 && onBatchRenameSubmit != null))
                                    ) {
                                        barMode = SelectionBarMode.RENAME
                                    } else {
                                        onBatchRename()
                                    }
                                }
                            )

                            SelectionIconOnlyButton(
                                icon = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.copy_action),
                                onClick = onCopy
                            )

                            SelectionIconOnlyButton(
                                icon = Icons.Outlined.ContentCut,
                                contentDescription = stringResource(R.string.cut_action),
                                onClick = onCut
                            )

                            if (onMoveToVault != null && !isDriveLocation) {
                                SelectionIconOnlyButton(
                                    icon = Icons.Outlined.EnhancedEncryption,
                                    contentDescription = stringResource(R.string.sel_move_to_vault),
                                    onClick = onMoveToVault
                                )
                            }

                            SelectionIconOnlyButton(
                                icon = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.delete_label),
                                isDestructive = true,
                                onClick = { barMode = SelectionBarMode.CONFIRM_DELETE }
                            )

                            if (onPaste != null) {
                                SelectionIconOnlyButton(
                                    icon = Icons.Outlined.ContentPaste,
                                    contentDescription = stringResource(R.string.sel_paste),
                                    onClick = onPaste
                                )
                            }

                            if (onInstallApks != null) {
                                SelectionIconOnlyButton(
                                    icon = if (isSingleApk) Icons.Default.Android else Icons.Default.Apps,
                                    contentDescription = if (isSingleApk) "Install" else "Batch Install",
                                    isHighlight = true,
                                    onClick = onInstallApks
                                )
                            }

                            if (onExportImagesAsPdf != null) {
                                SelectionIconOnlyButton(
                                    icon = Icons.Outlined.PictureAsPdf,
                                    contentDescription = "Export as PDF",
                                    isHighlight = true,
                                    onClick = onExportImagesAsPdf
                                )
                            }
                        }
                    }
                }

                SelectionBarMode.RENAME -> {
                    if (selectedItems.size == 1 && onRenameSingle != null) {
                        val target = selectedItems.first()
                        var newName by remember(target.path) { mutableStateOf(target.name) }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.sel_rename_item),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = LocalAppFont.current,
                                    color = colors.text
                                )
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .orionSpringClick(CircleShape) {
                                            haptics.tap()
                                            barMode = SelectionBarMode.ACTIONS
                                        }
                                        .background(colors.card, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.cancel),
                                        tint = colors.text,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = newName,
                                onValueChange = { newName = it },
                                singleLine = true,
                                label = { Text(stringResource(R.string.sel_new_name), fontFamily = LocalAppFont.current) },
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = colors.line.copy(alpha = 0.25f),
                                    focusedTextColor = colors.text,
                                    unfocusedTextColor = colors.text,
                                    focusedLabelColor = colors.accent,
                                    unfocusedLabelColor = colors.muted
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        val trimmed = newName.trim()
                                        if (trimmed.isNotEmpty() && trimmed != target.name) {
                                            onRenameSingle(target.path, trimmed)
                                            barMode = SelectionBarMode.ACTIONS
                                        }
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        haptics.tap()
                                        barMode = SelectionBarMode.ACTIONS
                                    },
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = stringResource(R.string.cancel),
                                        fontFamily = LocalAppFont.current,
                                        color = colors.text
                                    )
                                }
                                Button(
                                    onClick = {
                                        haptics.tap()
                                        val trimmed = newName.trim()
                                        if (trimmed.isNotEmpty()) {
                                            onRenameSingle(target.path, trimmed)
                                            barMode = SelectionBarMode.ACTIONS
                                        }
                                    },
                                    enabled = newName.trim().isNotEmpty(),
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accent,
                                        contentColor = colors.ink
                                    )
                                ) {
                                    Text(
                                        text = stringResource(R.string.save_action),
                                        fontFamily = LocalAppFont.current,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    } else if (selectedItems.isNotEmpty() && onBatchRenameSubmit != null) {
                        val first = selectedItems.sortedBy { it.name }.first()
                        val initBase = first.name.substringBeforeLast(".")
                        val initExt = if (first.name.contains(".")) first.name.substringAfterLast(".") else ""

                        var baseName by remember(selectedItems) { mutableStateOf(initBase) }
                        var extension by remember(selectedItems) { mutableStateOf(initExt) }
                        var numberingStyle by remember { mutableStateOf("0001") }
                        var isPrefix by remember { mutableStateOf(false) }

                        val previewText = remember(baseName, extension, numberingStyle, isPrefix) {
                            val num = when (numberingStyle) {
                                "None" -> ""
                                "(1)" -> "(1)"
                                else -> "1"
                            }
                            buildString {
                                if (num.isNotEmpty() && isPrefix) {
                                    append(num)
                                    append(if (numberingStyle == "0001") "_" else " ")
                                }
                                append(baseName)
                                if (num.isNotEmpty() && !isPrefix) {
                                    append(if (numberingStyle == "0001") "_" else " ")
                                    append(num)
                                }
                                if (extension.isNotBlank()) {
                                    append(".").append(extension.removePrefix("."))
                                }
                            }.trim()
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.sel_rename_n_items, selectedItems.size),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = LocalAppFont.current,
                                        color = colors.text
                                    )
                                    if (previewText.isNotEmpty()) {
                                        Text(
                                            text = "Preview: $previewText",
                                            fontSize = 11.5.sp,
                                            fontFamily = LocalAppFont.current,
                                            color = colors.muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .orionSpringClick(CircleShape) {
                                            haptics.tap()
                                            barMode = SelectionBarMode.ACTIONS
                                        }
                                        .background(colors.card, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.cancel),
                                        tint = colors.text,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = baseName,
                                    onValueChange = { baseName = it },
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.common_base_name), fontFamily = LocalAppFont.current) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1.7f)
                                )
                                OutlinedTextField(
                                    value = extension,
                                    onValueChange = { extension = it },
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.common_ext), fontFamily = LocalAppFont.current) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("0001" to "1, 2, 3", "(1)" to "(1), (2)", "None" to "No #").forEach { (style, label) ->
                                    OrionChoicePill(
                                        selected = numberingStyle == style,
                                        label = label,
                                        onClick = {
                                            haptics.tap()
                                            numberingStyle = style
                                        }
                                    )
                                }
                                OrionChoicePill(
                                    selected = isPrefix,
                                    label = if (isPrefix) "Prefix" else "Suffix",
                                    onClick = {
                                        haptics.tap()
                                        isPrefix = !isPrefix
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        haptics.tap()
                                        barMode = SelectionBarMode.ACTIONS
                                    },
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    shape = CircleShape
                                ) {
                                    Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.text)
                                }
                                Button(
                                    onClick = {
                                        haptics.tap()
                                        onBatchRenameSubmit(baseName.trim(), extension.trim(), 0, 1, isPrefix, numberingStyle)
                                        barMode = SelectionBarMode.ACTIONS
                                    },
                                    enabled = baseName.isNotBlank(),
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accent,
                                        contentColor = colors.ink
                                    )
                                ) {
                                    Text(stringResource(R.string.common_apply), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                SelectionBarMode.CONFIRM_DELETE -> {
                    val title = when {
                        selectedItems.size == 1 -> "Delete \"${selectedItems.first().name}\"?"
                        selectedCount == 1 -> "Delete selected item?"
                        else -> "Delete $selectedCount items?"
                    }
                    val subtitle = when {
                        isDriveLocation -> "Deleting is irreversible."
                        isRecycleBinEnabled -> "Items will be moved to Trash."
                        else -> "This action cannot be undone."
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = LocalAppFont.current,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                fontSize = 12.5.sp,
                                fontFamily = LocalAppFont.current,
                                color = colors.muted
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    haptics.tap()
                                    barMode = SelectionBarMode.ACTIONS
                                },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = CircleShape
                            ) {
                                Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.text)
                            }
                            val (delBg, delFg) = orionTonal(ExpressiveTokens.OrionRose)
                            Button(
                                onClick = {
                                    haptics.delete()
                                    barMode = SelectionBarMode.ACTIONS
                                    onDelete()
                                },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = delBg,
                                    contentColor = delFg
                                )
                            ) {
                                Text(
                                    text = stringResource(R.string.delete_action),
                                    fontFamily = LocalAppFont.current,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionIconOnlyButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isDestructive: Boolean = false,
    isHighlight: Boolean = false,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current

    val (delBg, delFg) = orionTonal(ExpressiveTokens.OrionRose)
    val containerBg = when {
        isDestructive -> delBg
        isHighlight -> colors.accent
        else -> colors.card
    }
    val contentColor = when {
        isDestructive -> delFg
        isHighlight -> colors.ink
        else -> colors.text
    }

    Box(
        modifier = modifier
            .size(38.dp)
            .orionSpringClick(CircleShape) {
                haptics.tap()
                onClick()
            }
            .background(containerBg, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(19.dp)
        )
    }
}
