package com.filo.filemanager.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.R
import com.filo.filemanager.archive.ArchiveProgress
import com.filo.filemanager.haptics.rememberHapticsController
import com.filo.filemanager.ui.expressive.CookieIconButton
import com.filo.filemanager.ui.expressive.ExpressiveMotion
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.LocalReducedMotion
import com.filo.filemanager.ui.expressive.OrionShapes
import com.filo.filemanager.ui.expressive.OrionTonalIcon
import com.filo.filemanager.ui.expressive.orionSpringClick
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlin.math.roundToInt

@Composable
fun UnifiedBottomPill(
    state: AppState,
    archiveProgress: ArchiveProgress?,
    onCancelExtract: () -> Unit,
    onAction: (AppAction) -> Unit,
    capturedTargetFolderName: String?,
    onCaptureTargetFolder: (String?) -> Unit,
    filoNavContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    showNavDock: Boolean = true
) {
    val bottomState = when {
        archiveProgress is ArchiveProgress.Running || archiveProgress is ArchiveProgress.Complete -> 4
        state.pasteProgress != null -> 0
        state.organisePendingFiles.isNotEmpty() -> 5
        state.clipboardPaths.isNotEmpty() -> 2
        showNavDock -> 3
        else -> -1
    }

    val reduced = LocalReducedMotion.current

    AnimatedContent(
        targetState = bottomState,
        transitionSpec = {
            val contentTransform = if (reduced) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                (fadeIn(ExpressiveMotion.ExpandFadeIn) +
                    scaleIn(initialScale = 0.96f, animationSpec = ExpressiveMotion.SpringSpec))
                    .togetherWith(
                        fadeOut(ExpressiveMotion.CollapseFadeOut) +
                            scaleOut(targetScale = 0.96f, animationSpec = ExpressiveMotion.FastTween)
                    )
            }
            contentTransform using SizeTransform(clip = false) { _, _ ->
                if (reduced) snap() else ExpressiveMotion.ExpandSizeTween
            }
        },
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier,
        label = "unified_pill"
    ) { target ->
        when (target) {
            4 -> if (archiveProgress != null) {
                Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp)) {
                    ExtractingStatePill(state, archiveProgress, onCancelExtract, Modifier.fillMaxWidth())
                }
            }
            0 -> Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp)) {
                PastingStatePill(state, onAction, capturedTargetFolderName, Modifier.fillMaxWidth())
            }
            5 -> Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp)) {
                OrganisePendingPill(state, onAction, Modifier.fillMaxWidth())
            }
            2 -> ClipboardArmedPill(state, onAction, onCaptureTargetFolder, Modifier.fillMaxWidth())
            3 -> Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp)) {
                filoNavContent()
            }
            else -> Spacer(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun OrganisePendingPill(
    state: AppState,
    onAction: (AppAction) -> Unit,
    modifier: Modifier = Modifier
) {
    var filesExpanded by remember { mutableStateOf(false) }
    val haptics = rememberHapticsController { state.haptics }
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current

    val fileCount = state.organisePendingFiles.size
    val fileNames = state.organisePendingFiles.map { it.name }

    val cornerRadius by animateDpAsState(
        targetValue = if (filesExpanded) 26.dp else 32.dp,
        animationSpec = if (reduced) snap() else ExpressiveMotion.FastDpTween,
        label = "pill_corner"
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (filesExpanded) 180f else 0f,
        animationSpec = if (reduced) snap() else tween(220, easing = ExpressiveMotion.EmphasizedEasing),
        label = "chevron_rot"
    )
    val shape = RoundedCornerShape(cornerRadius)

    Column(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .shadow(14.dp, shape, spotColor = colors.shadow.copy(alpha = 0.28f))
            .clip(shape)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 1.2f), shape)
    ) {
        AnimatedVisibility(
            visible = filesExpanded,
            enter = if (reduced) fadeIn(snap()) else (
                expandVertically(ExpressiveMotion.ExpandSizeTween) +
                    fadeIn(ExpressiveMotion.ExpandFadeIn)
            ),
            exit = if (reduced) fadeOut(snap()) else (
                shrinkVertically(ExpressiveMotion.ExpandSizeTween) +
                    fadeOut(ExpressiveMotion.CollapseFadeOut)
            )
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(fileNames) { name ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.card)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, contentDescription = null, tint = colors.muted, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = name,
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.sp,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrionTonalIcon(
                icon = Icons.Outlined.AutoFixHigh,
                accent = ExpressiveTokens.OrionTeal,
                size = 40.dp,
                shape = OrionShapes.Cookie9Shape
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { haptics.tap(); filesExpanded = !filesExpanded }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = pluralStringResource(R.plurals.items_ready, fileCount, fileCount),
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.size(16.dp).rotate(chevronRotation)
                    )
                }
                Text(
                    text = stringResource(R.string.pill_ready_organise),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = colors.muted
                )
            }
            TextButton(
                onClick = { haptics.tap(); onAction(AppAction.CancelOrganiseDownloads) }
            ) {
                Text(
                    text = stringResource(R.string.cancel),
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    color = colors.muted
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Row(
                modifier = Modifier
                    .orionSpringClick(CircleShape) {
                        haptics.tap()
                        onAction(AppAction.ConfirmOrganiseDownloads)
                    }
                    .background(colors.accent, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = colors.ink, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.pill_organise),
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.ink
                )
            }
        }
    }
}

@Composable
fun ClipboardArmedPill(
    state: AppState,
    onAction: (AppAction) -> Unit,
    onCaptureTargetFolder: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    val haptics = rememberHapticsController { state.haptics }
    val colors = ExpressiveTheme.colors

    val fileCount = state.clipboardPaths.size
    val fileNames = state.clipboardPaths.map { it.substringAfterLast("/") }
    val isCut = state.clipboardAction == "cut"

    val reduced = LocalReducedMotion.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = if (reduced) snap() else tween(220, easing = ExpressiveMotion.EmphasizedEasing),
        label = "clipboard_chevron_rot"
    )
    val bottomPadding by animateDpAsState(
        targetValue = if (isExpanded) 16.dp else 10.dp,
        animationSpec = if (reduced) snap() else ExpressiveMotion.FastDpTween,
        label = "clipboard_bottom_pad"
    )
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, sheetShape, spotColor = colors.shadow.copy(alpha = 0.28f))
            .clip(sheetShape)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), sheetShape)
            .navigationBarsPadding()
            .padding(top = 10.dp, bottom = bottomPadding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .width(38.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.muted.copy(alpha = 0.38f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    haptics.tap()
                    isExpanded = !isExpanded
                }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrionTonalIcon(
                icon = if (isCut) Icons.Outlined.ContentCut else Icons.Outlined.ContentCopy,
                accent = if (isCut) ExpressiveTokens.OrionAmber else ExpressiveTokens.OrionBlue,
                size = 44.dp,
                shape = OrionShapes.Cookie9Shape
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            haptics.tap()
                            isExpanded = !isExpanded
                        }
                    )
            ) {
                Text(
                    text = if (fileCount == 1) {
                        "1 item to ${if (isCut) "move" else "copy"}"
                    } else {
                        "$fileCount items to ${if (isCut) "move" else "copy"}"
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalAppFont.current,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isExpanded) {
                        "Target: ${state.currentFolderName ?: "Current folder"}"
                    } else {
                        "Tap to preview • ${state.currentFolderName ?: "Current folder"}"
                    },
                    fontSize = 12.5.sp,
                    fontFamily = LocalAppFont.current,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            CookieIconButton(
                onClick = {
                    haptics.copyPaste()
                    onCaptureTargetFolder(state.currentFolderName ?: "Current Folder")
                    onAction(AppAction.PasteClipboard(state.location))
                },
                icon = Icons.Default.ContentPaste,
                bgColor = colors.accent,
                iconTint = colors.ink,
                description = if (isCut) "Move here" else "Paste here",
                size = 38.dp,
                iconSize = 18.dp,
                lobes = 8
            )

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .orionSpringClick(CircleShape) {
                        haptics.tap()
                        isExpanded = !isExpanded
                    }
                    .background(colors.card, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = if (isExpanded) "Collapse" else "Expand details",
                    tint = colors.text,
                    modifier = Modifier.size(20.dp).rotate(chevronRotation)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .orionSpringClick(CircleShape) {
                        haptics.tap()
                        onAction(AppAction.ClearClipboard)
                    }
                    .background(colors.card, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.pill_cancel_clipboard),
                    tint = colors.text,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = if (reduced) fadeIn(snap()) else (
                expandVertically(animationSpec = ExpressiveMotion.ExpandSizeTween) +
                    fadeIn(animationSpec = ExpressiveMotion.ExpandFadeIn)
            ),
            exit = if (reduced) fadeOut(snap()) else (
                shrinkVertically(animationSpec = ExpressiveMotion.ExpandSizeTween) +
                    fadeOut(animationSpec = ExpressiveMotion.CollapseFadeOut)
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 140.dp)
                        .padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(fileNames) { name ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.card)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                                contentDescription = null,
                                tint = colors.muted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = name,
                                fontFamily = LocalAppFont.current,
                                fontSize = 13.sp,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            haptics.copyPaste()
                            onAction(AppAction.ClearClipboard)
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.card,
                            contentColor = colors.text
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = LocalAppFont.current
                        )
                    }

                    Button(
                        onClick = {
                            haptics.copyPaste()
                            onCaptureTargetFolder(state.currentFolderName ?: "Current Folder")
                            onAction(AppAction.PasteClipboard(state.location))
                        },
                        modifier = Modifier.weight(1.4f).height(46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.ink
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = null,
                            tint = colors.ink,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isCut) "Move Here" else "Paste Here",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = LocalAppFont.current
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PastingStatePill(
    state: AppState,
    onAction: (AppAction) -> Unit,
    capturedTargetFolderName: String?,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHapticsController { state.haptics }
    val colors = ExpressiveTheme.colors
    val fileCount = state.clipboardPaths.size
    val fileNames = state.clipboardPaths.map { it.substringAfterLast("/") }
    val progress = state.pasteProgress ?: 0f
    val currentFileIndex = (progress * fileCount).toInt().coerceIn(0, (fileCount - 1).coerceAtLeast(0))
    val currentFileName = fileNames.getOrNull(currentFileIndex) ?: ""
    val targetName = capturedTargetFolderName ?: state.currentFolderName ?: "Folder"
    val pillShape = RoundedCornerShape(28.dp)

    Column(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .shadow(12.dp, pillShape, spotColor = colors.shadow.copy(alpha = 0.26f))
            .clip(pillShape)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 1.2f), pillShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrionTonalIcon(
                icon = if (state.clipboardAction == "cut") Icons.Outlined.ContentCut else Icons.Outlined.ContentCopy,
                accent = ExpressiveTokens.OrionBlue,
                size = 38.dp,
                shape = OrionShapes.Cookie9Shape
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val statusText = if (state.isPastePaused) stringResource(R.string.paused) else if (state.clipboardAction == "cut") stringResource(R.string.moving) else stringResource(R.string.copying)
                Text(
                    text = stringResource(R.string.status_and_filename, statusText, currentFileName),
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.into_target, targetName),
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.percentage, (progress * 100).roundToInt()),
                fontFamily = LocalAppFont.current,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = colors.accent
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .orionSpringClick(CircleShape) { haptics.copyPaste(); onAction(AppAction.TogglePastePause) }
                    .background(colors.card, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state.isPastePaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = null,
                    tint = colors.text,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .orionSpringClick(CircleShape) { haptics.copyPaste(); onAction(AppAction.CancelPaste) }
                    .background(colors.card, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.cancel),
                    tint = colors.muted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        val animatedProgress by animateFloatAsState(
            targetValue = progress,
            animationSpec = tween(120, easing = LinearEasing),
            label = "paste_prog"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .height(6.dp)
                .clip(CircleShape)
                .background(colors.insetCard)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedProgress)
                    .clip(CircleShape)
                    .background(if (state.isPastePaused) colors.muted else colors.accent)
            )
        }
    }
}

@Composable
fun ExtractingStatePill(
    state: AppState,
    progressState: ArchiveProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHapticsController { state.haptics }
    val colors = ExpressiveTheme.colors
    val isComplete = progressState is ArchiveProgress.Complete
    val runningState = progressState as? ArchiveProgress.Running
    val progress = if (isComplete) 1f else if (runningState != null && runningState.filesTotal > 0) runningState.filesDone.toFloat() / runningState.filesTotal else 0f

    val statusText = if (isComplete) "Extraction complete" else "Extracting archive..."
    val entryName = if (isComplete) "All files extracted" else runningState?.currentEntryName ?: ""
    val pillShape = RoundedCornerShape(28.dp)

    Column(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .shadow(12.dp, pillShape, spotColor = colors.shadow.copy(alpha = 0.26f))
            .clip(pillShape)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 1.2f), pillShape)
            .then(
                if (isComplete) Modifier.clickable { haptics.tap(); onCancel() } else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrionTonalIcon(
                icon = if (isComplete) Icons.Outlined.CheckCircle else Icons.Outlined.FolderZip,
                accent = if (isComplete) ExpressiveTokens.OrionGreen else ExpressiveTokens.OrionPurple,
                size = 38.dp,
                shape = OrionShapes.Cookie9Shape
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = statusText,
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entryName,
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${(progress * 100).roundToInt()}%",
                fontFamily = LocalAppFont.current,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = colors.accent
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .orionSpringClick(CircleShape) { haptics.copyPaste(); onCancel() }
                    .background(colors.card, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.cancel),
                    tint = colors.muted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        val animatedProgress by animateFloatAsState(
            targetValue = progress,
            animationSpec = tween(120, easing = LinearEasing),
            label = "extract_prog"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .height(6.dp)
                .clip(CircleShape)
                .background(colors.insetCard)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedProgress)
                    .clip(CircleShape)
                    .background(if (isComplete) ExpressiveTokens.OrionGreen else colors.accent)
            )
        }
    }
}
