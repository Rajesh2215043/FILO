package com.filo.filemanager.ui.expressive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.FileDetails
import com.filo.filemanager.FileItem
import com.filo.filemanager.ui.ExpressiveCircularLoader
import com.filo.filemanager.ui.theme.LocalAppFont

/**
 * Orion-styled bottom sheet for file/folder details and primary actions (Share / Open With / Rename / Hide / Delete).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileInfoBottomSheet(
    file: FileItem,
    fileDetails: FileDetails?,
    onDismissRequest: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onToggleHide: () -> Unit = {},
    onOpenWith: (() -> Unit)? = null,
    onExport: (() -> Unit)? = null,
    isPinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = ExpressiveTheme.colors
    val categoryColor = ExpressiveColors.categorySemantic(file.type)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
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
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.muted.copy(alpha = 0.35f))
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = if (file.type == "folder") Icons.Outlined.Folder else Icons.Outlined.Description,
                    accent = categoryColor,
                    size = 44.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.name,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = LocalAppFont.current,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (file.type == "folder") "Folder" else file.size,
                        fontSize = 12.5.sp,
                        fontFamily = LocalAppFont.current,
                        color = colors.muted
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .orionSpringClick(CircleShape, onClick = onDismissRequest)
                        .background(colors.card)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = colors.text,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Primary actions row
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OrionActionTile(
                        title = "Share",
                        icon = Icons.Outlined.Share,
                        accent = ExpressiveColors.OrionBlue,
                        onClick = onShare
                    )
                    if (file.type != "folder" && onOpenWith != null) {
                        OrionActionTile(
                            title = "Open With",
                            icon = Icons.AutoMirrored.Outlined.OpenInNew,
                            accent = ExpressiveColors.OrionGreen,
                            onClick = onOpenWith
                        )
                    }
                    OrionActionTile(
                        title = "Rename",
                        icon = Icons.Outlined.Edit,
                        accent = ExpressiveColors.OrionAmber,
                        onClick = onRename
                    )
                    if (onTogglePin != null) {
                        OrionActionTile(
                            title = if (isPinned) "Unpin" else "Pin",
                            icon = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            accent = ExpressiveColors.OrionAmber,
                            onClick = onTogglePin
                        )
                    }
                    if (onExport != null) {
                        OrionActionTile(
                            title = "Export",
                            icon = Icons.Outlined.IosShare,
                            accent = ExpressiveColors.OrionTeal,
                            onClick = onExport
                        )
                    }
                    val isHidden = file.name.startsWith(".")
                    OrionActionTile(
                        title = if (isHidden) "Unhide" else "Hide",
                        icon = if (isHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        accent = ExpressiveColors.OrionPurple,
                        onClick = onToggleHide
                    )
                    OrionActionTile(
                        title = "Delete",
                        icon = Icons.Outlined.Delete,
                        accent = ExpressiveColors.OrionRose,
                        onClick = onDelete
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Segmented metadata rows
            if (fileDetails == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.card)
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ExpressiveCircularLoader(size = 20.dp, strokeWidth = 2.5.dp, color = colors.accent)
                        Text(
                            text = "Loading details…",
                            fontSize = 13.sp,
                            fontFamily = LocalAppFont.current,
                            color = colors.muted
                        )
                    }
                }
            } else {
                val stats = listOfNotNull(
                    "Type" to if (file.type == "folder" || fileDetails.isFolder) "Folder" else file.type.replaceFirstChar { it.uppercase() },
                    "Size" to fileDetails.size,
                    fileDetails.itemCount?.let { "Items" to it.toString() },
                    "Modified" to fileDetails.changed,
                    "Owner" to fileDetails.owner,
                    fileDetails.format?.let { "Format" to it },
                    fileDetails.resolution?.let { "Resolution" to it },
                    fileDetails.duration?.let { "Duration" to it }
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    stats.forEachIndexed { index, (label, value) ->
                        val shape = orionSegmentedShape(index, stats.size, outerRadius = 20.dp, innerRadius = 6.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(colors.card)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = LocalAppFont.current,
                                color = colors.muted
                            )
                            Text(
                                text = value,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = LocalAppFont.current,
                                color = colors.text,
                                textAlign = TextAlign.End,
                                modifier = Modifier.padding(start = 16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Location path card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.card)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Location",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = LocalAppFont.current,
                    color = colors.muted
                )
                Text(
                    text = fileDetails?.path ?: file.path,
                    fontSize = 13.sp,
                    fontFamily = LocalAppFont.current,
                    color = colors.text,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun OrionActionTile(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val (tonalBg, tonalFg) = orionTonal(accent)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(min = 58.dp)
            .orionSpringClick(RoundedCornerShape(18.dp), onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(OrionShapes.Cookie6Shape)
                .background(tonalBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = tonalFg,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = LocalAppFont.current,
            color = colors.text,
            maxLines = 1
        )
    }
}
