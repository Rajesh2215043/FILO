package com.filo.filemanager.ui.expressive

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.R
import com.filo.filemanager.FileDetails
import com.filo.filemanager.FileItem
import com.filo.filemanager.ui.ExpressiveCircularLoader
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.launch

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
                        contentDescription = stringResource(R.string.common_close),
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
                        title = stringResource(R.string.share),
                        icon = Icons.Outlined.Share,
                        accent = ExpressiveColors.OrionBlue,
                        onClick = onShare
                    )
                    if (file.type != "folder" && onOpenWith != null) {
                        OrionActionTile(
                            title = stringResource(R.string.post_open_with),
                            icon = Icons.AutoMirrored.Outlined.OpenInNew,
                            accent = ExpressiveColors.OrionGreen,
                            onClick = onOpenWith
                        )
                    }
                    OrionActionTile(
                        title = stringResource(R.string.rename_action),
                        icon = Icons.Outlined.Edit,
                        accent = ExpressiveColors.OrionAmber,
                        onClick = onRename
                    )
                    if (onTogglePin != null) {
                        OrionActionTile(
                            title = if (isPinned) stringResource(R.string.post_unpin) else stringResource(R.string.pin_file),
                            icon = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            accent = ExpressiveColors.OrionAmber,
                            onClick = onTogglePin
                        )
                    }
                    if (onExport != null) {
                        OrionActionTile(
                            title = stringResource(R.string.post_export),
                            icon = Icons.Outlined.IosShare,
                            accent = ExpressiveColors.OrionTeal,
                            onClick = onExport
                        )
                    }
                    val isHidden = file.name.startsWith(".")
                    OrionActionTile(
                        title = if (isHidden) stringResource(R.string.post_unhide) else stringResource(R.string.post_hide),
                        icon = if (isHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        accent = ExpressiveColors.OrionPurple,
                        onClick = onToggleHide
                    )
                    OrionActionTile(
                        title = stringResource(R.string.delete_label),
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
                            text = stringResource(R.string.common_loading_details),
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
                    text = stringResource(R.string.common_location),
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

            // EXIF Metadata & Privacy Strip + Checksum Verifier (local files only)
            val resolvedPath = fileDetails?.path ?: file.path
            if (file.type != "folder" && resolvedPath.startsWith("/")) {
                Spacer(modifier = Modifier.height(10.dp))
                FileExifSection(path = resolvedPath)
                Spacer(modifier = Modifier.height(10.dp))
                FileChecksumSection(path = resolvedPath)
            }
        }
    }
}

@Composable
private fun FileExifSection(path: String) {
    val canExif = remember(path) { FileMetadataUtils.canHaveExif(path) }
    if (!canExif) return
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exif by remember(path) { mutableStateOf<ExifMetadata?>(null) }
    var loaded by remember(path) { mutableStateOf(false) }
    var expanded by remember(path) { mutableStateOf(false) }
    var stripping by remember { mutableStateOf(false) }

    LaunchedEffect(path) {
        exif = FileMetadataUtils.readExifMetadata(path)
        loaded = true
    }

    val meta = exif ?: return
    val rows = remember(meta) { meta.toDisplayRows() }
    if (!loaded || rows.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhotoCamera,
                    contentDescription = null,
                    tint = ExpressiveColors.OrionTeal,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.post_exif),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalAppFont.current,
                    color = colors.text
                )
                if (meta.hasGps) {
                    Text(
                        text = "GPS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = ExpressiveColors.OrionRose,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ExpressiveColors.OrionRose.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { (k, v) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(k, fontSize = 12.sp, color = colors.muted, fontFamily = LocalAppFont.current)
                        Text(
                            v,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (k.startsWith("Location")) ExpressiveColors.OrionRose else colors.text,
                            fontFamily = LocalAppFont.current,
                            textAlign = TextAlign.End
                        )
                    }
                }
                if (FileMetadataUtils.canStripExif(path)) {
                    Spacer(modifier = Modifier.height(4.dp))
                    FilledTonalButton(
                        onClick = {
                            if (!stripping) {
                                stripping = true
                                scope.launch {
                                    val ok = FileMetadataUtils.shareWithoutLocation(context, path)
                                    stripping = false
                                    if (!ok) {
                                        Toast.makeText(context, "Could not strip EXIF metadata", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Outlined.LocationOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (stripping) "Preparing clean copy…" else "Share without EXIF & GPS",
                            fontSize = 12.5.sp,
                            fontFamily = LocalAppFont.current
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileChecksumSection(path: String) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var checksums by remember(path) { mutableStateOf<FileChecksums?>(null) }
    var computing by remember(path) { mutableStateOf(false) }
    var compareInput by remember(path) { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Fingerprint,
                    contentDescription = null,
                    tint = ExpressiveColors.OrionPurple,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.post_checksums),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalAppFont.current,
                    color = colors.text
                )
            }
            if (checksums == null) {
                TextButton(
                    onClick = {
                        if (!computing) {
                            computing = true
                            scope.launch {
                                checksums = FileMetadataUtils.computeChecksums(path)
                                computing = false
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    if (computing) {
                        ExpressiveCircularLoader(size = 14.dp, strokeWidth = 2.dp, color = colors.accent)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Hashing…", fontSize = 12.sp)
                    } else {
                        Text("Calculate", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        val h = checksums
        if (h != null) {
            listOf("MD5" to h.md5, "SHA-1" to h.sha1, "SHA-256" to h.sha256).forEach { (algo, value) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.container)
                        .clickable {
                            clipboard.setText(AnnotatedString(value))
                            Toast.makeText(context, "$algo copied", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(algo, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.muted)
                        Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.set_copy_title, algo), tint = colors.muted, modifier = Modifier.size(14.dp))
                    }
                    Text(
                        text = value,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colors.text,
                        lineHeight = 14.sp
                    )
                }
            }

            val cleanCompare = compareInput.trim().lowercase()
            val matchedAlgo = when (cleanCompare) {
                "" -> null
                h.md5 -> "MD5"
                h.sha1 -> "SHA-1"
                h.sha256 -> "SHA-256"
                else -> "NONE"
            }

            OutlinedTextField(
                value = compareInput,
                onValueChange = { compareInput = it },
                placeholder = { Text("Paste hash to verify…", fontSize = 12.sp) },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontSize = 11.5.sp, fontFamily = FontFamily.Monospace),
                trailingIcon = {
                    IconButton(onClick = {
                        compareInput = clipboard.getText()?.text?.trim().orEmpty()
                    }) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = stringResource(R.string.post_paste), modifier = Modifier.size(18.dp))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
            if (matchedAlgo != null) {
                val isMatch = matchedAlgo != "NONE"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isMatch) Icons.Filled.CheckCircle else Icons.Filled.Error,
                        contentDescription = null,
                        tint = if (isMatch) ExpressiveColors.OrionGreen else ExpressiveColors.OrionRose,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isMatch) "Verified match ($matchedAlgo)" else "Mismatch — hash does not match MD5, SHA-1, or SHA-256",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isMatch) ExpressiveColors.OrionGreen else ExpressiveColors.OrionRose
                    )
                }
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
