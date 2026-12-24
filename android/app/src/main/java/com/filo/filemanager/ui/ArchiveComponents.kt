package com.filo.filemanager.ui

import androidx.compose.animation.core.animateFloatAsState
import com.filo.filemanager.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont

@Composable
fun ArchiveFileCard(
    cornerRoundness: Float,
    name: String,
    meta: String,
    itemCount: String,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val cardShape = RoundedCornerShape(22.dp)
    val (pillBg, pillFg) = orionTonal(ExpressiveColors.OrionPurple)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .orionSpringClick(cardShape) { haptics.tap(); onClick() }
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), cardShape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OrionTonalIcon(
            icon = Icons.Outlined.FolderZip,
            accent = ExpressiveColors.OrionPurple,
            size = 44.dp
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                fontFamily = LocalAppFont.current,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = meta,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillBg)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = itemCount,
                fontFamily = LocalAppFont.current,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = pillFg
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveExtractDialog(
    cornerRoundness: Float = 0.5f,
    archiveName: String,
    itemCount: String,
    isRar: Boolean,
    onExtractHere: () -> Unit,
    onExtractTo: () -> Unit,
    onViewContents: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val colors = ExpressiveTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val subtitleText = buildString {
        if (itemCount.isNotBlank()) {
            append(itemCount)
            append(" · ")
        }
        append(if (isRar) "RAR Archive" else "Archive")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.container)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.muted.copy(alpha = 0.35f))
                    .align(Alignment.CenterHorizontally)
            )

            OrionSheetTitle(
                title = archiveName,
                subtitle = subtitleText,
                icon = Icons.Outlined.FolderZip,
                accent = ExpressiveColors.OrionPurple
            )

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                OrionArchiveActionRow(
                    icon = Icons.Outlined.Unarchive,
                    title = stringResource(R.string.archive_extract_here),
                    subtitle = stringResource(R.string.archive_extract_here_sub),
                    accent = ExpressiveColors.OrionTeal,
                    index = 0,
                    totalCount = 4,
                    onClick = {
                        haptics.tap()
                        onExtractHere()
                    }
                )
                OrionArchiveActionRow(
                    icon = Icons.AutoMirrored.Outlined.DriveFileMove,
                    title = stringResource(R.string.archive_extract_to),
                    subtitle = stringResource(R.string.archive_extract_to_sub),
                    accent = ExpressiveColors.OrionBlue,
                    index = 1,
                    totalCount = 4,
                    onClick = {
                        haptics.tap()
                        onExtractTo()
                    }
                )
                OrionArchiveActionRow(
                    icon = Icons.Outlined.Visibility,
                    title = stringResource(R.string.archive_view_contents),
                    subtitle = stringResource(R.string.archive_view_contents_sub),
                    accent = ExpressiveColors.OrionPurple,
                    index = 2,
                    totalCount = 4,
                    onClick = {
                        haptics.tap()
                        onViewContents()
                    }
                )
                OrionArchiveActionRow(
                    icon = Icons.Outlined.Delete,
                    title = stringResource(R.string.archive_delete),
                    subtitle = stringResource(R.string.archive_delete_sub),
                    accent = ExpressiveColors.OrionRose,
                    isDestructive = true,
                    index = 3,
                    totalCount = 4,
                    onClick = {
                        haptics.delete()
                        onDelete()
                    }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = {
                    haptics.tap()
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 24.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.card,
                    contentColor = colors.text
                )
            ) {
                Text(
                    text = stringResource(R.string.cancel),
                    fontFamily = LocalAppFont.current,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun OrionArchiveActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    index: Int,
    totalCount: Int,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val shape = orionSegmentedShape(index, totalCount, outerRadius = 20.dp, innerRadius = 6.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .orionSpringClick(shape, onClick = onClick)
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OrionTonalIcon(
            icon = icon,
            accent = accent,
            size = 40.dp
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isDestructive) ExpressiveColors.OrionRose else colors.text
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = subtitle,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
            contentDescription = null,
            tint = colors.muted.copy(alpha = 0.55f),
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
fun ArchiveExtractProgressDialog(
    cornerRoundness: Float,
    archiveName: String,
    progress: Float,
    filesDone: Int,
    filesTotal: Int,
    onDismissWhenComplete: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val isComplete = progress >= 1f
    val animProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = ExpressiveMotion.FastTween,
        label = "extract_progress"
    )

    AlertDialog(
        onDismissRequest = { if (isComplete) onDismissWhenComplete() },
        containerColor = colors.container,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = if (isComplete) Icons.Outlined.CheckCircle else Icons.Outlined.Unarchive,
                    accent = if (isComplete) ExpressiveColors.OrionGreen else ExpressiveColors.OrionPurple,
                    size = 42.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isComplete) "Extraction complete" else "Extracting archive…",
                        fontFamily = LocalAppFont.current,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    Text(
                        text = archiveName,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.archive_files_progress, filesDone, filesTotal),
                        fontFamily = LocalAppFont.current,
                        fontSize = 13.sp,
                        color = colors.muted
                    )
                    Text(
                        text = "${(animProgress * 100).toInt()}%",
                        fontFamily = LocalAppFont.current,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.accent
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(colors.card)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animProgress)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(if (isComplete) ExpressiveColors.OrionGreen else colors.accent)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { haptics.tap(); onDismissWhenComplete() },
                enabled = isComplete,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.ink,
                    disabledContainerColor = colors.card,
                    disabledContentColor = colors.muted
                )
            ) {
                Text(
                    text = if (isComplete) "Done" else "Working…",
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    )
}

@Composable
fun ArchivePasswordDialog(
    cornerRoundness: Float,
    archiveName: String,
    attemptFailed: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.archive_password_required),
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    Text(
                        text = archiveName,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.archive_password_label), fontFamily = LocalAppFont.current) },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = colors.muted
                            )
                        }
                    },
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
                if (attemptFailed) {
                    Text(
                        text = stringResource(R.string.archive_password_wrong),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = ExpressiveColors.OrionRose
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(password) },
                enabled = password.isNotEmpty(),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
            ) {
                Text(stringResource(R.string.archive_unlock), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = { haptics.tap(); onDismiss() }, shape = CircleShape) {
                Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
            }
        }
    )
}

@Composable
fun ArchiveFailedDialog(
    cornerRoundness: Float,
    archiveName: String,
    reason: String,
    onDismiss: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.container,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = Icons.Outlined.ErrorOutline,
                    accent = ExpressiveColors.OrionRose,
                    size = 40.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.archive_extraction_failed),
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    Text(
                        text = archiveName,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Text(
                text = reason,
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                color = colors.muted
            )
        },
        confirmButton = {
            Button(
                onClick = { haptics.tap(); onDismiss() },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
            ) {
                Text(stringResource(R.string.archive_dismiss), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
