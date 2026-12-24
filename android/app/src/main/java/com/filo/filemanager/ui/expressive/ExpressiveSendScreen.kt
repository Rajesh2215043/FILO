package com.filo.filemanager.ui.expressive

import android.os.Build
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.localsend.NearbyPeer
import com.filo.filemanager.localsend.TransferStatus
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Orion-styled Send & Receive Screen:
 * - Concentric-ring radar respecting LocalReducedMotion
 * - Orion tonal active transfer hero card
 * - Segmented staged files / choose files & receive toggle cards
 * - Discovered LocalSend v2 peers in segmented cards with CircleShape Send button
 */
@Composable
fun ExpressiveSendScreen(
    state: AppState,
    onAction: (AppAction) -> Unit = {},
    onMenuClick: () -> Unit = {},
    onTrashClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val localAlias = state.nearbyDeviceName.ifEmpty { "${Build.MANUFACTURER} ${Build.MODEL}" }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                val stagingDir = File(context.cacheDir, "send_staging").apply { mkdirs() }
                val staged = uris.mapNotNull { uri ->
                    try {
                        var name = "file_${System.currentTimeMillis()}"
                        var size = 0L
                        val cursor = context.contentResolver.query(uri, null, null, null, null)
                        cursor?.use {
                            if (it.moveToFirst()) {
                                val nameIdx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                val sizeIdx = it.getColumnIndex(OpenableColumns.SIZE)
                                if (nameIdx >= 0) name = it.getString(nameIdx)
                                if (sizeIdx >= 0) size = it.getLong(sizeIdx)
                            }
                        }

                        val targetFile = File(stagingDir, "${System.currentTimeMillis()}_$name")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(targetFile).use { output ->
                                input.copyTo(output)
                            }
                        }

                        val finalSize = if (size > 0) size else targetFile.length()
                        FileItem(
                            id = targetFile.hashCode(),
                            path = targetFile.absolutePath,
                            name = name,
                            type = name.substringAfterLast(".", "file"),
                            kind = "File",
                            size = Formatter.formatFileSize(context, finalSize),
                            changed = "",
                            owner = "",
                            sizeBytes = finalSize,
                            lastModified = targetFile.lastModified()
                        )
                    } catch (_: Exception) {
                        null
                    }
                }

                if (staged.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        onAction(AppAction.NearbyShareAction.StageFiles(staged))
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(bottom = 132.dp)
    ) {
        item(key = "send_header") {
            ExpressiveScreenHeader(
                title = stringResource(R.string.send_and_receive),
                subtitle = stringResource(R.string.settings_nearby_share),
                leftIcon = Icons.AutoMirrored.Outlined.Send,
                onLeftClick = null,
                leftDescription = stringResource(R.string.send_and_receive),
                rightAction = {
                    OrionSettingsAndTrashActions(
                        onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                        onTrashClick = onTrashClick,
                        trashBadgeCount = state.trashFiles.size
                    )
                },
                showSearch = false,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Active Transfer Card
        if (state.activeNearbyTransfer != null) {
            val session = state.activeNearbyTransfer
            item(key = "active_transfer") {
                val (heroBg, heroFg) = orionTonal(
                    when (session.status) {
                        TransferStatus.COMPLETED -> ExpressiveTokens.OrionGreen
                        TransferStatus.FAILED, TransferStatus.REJECTED, TransferStatus.CANCELLED -> ExpressiveTokens.OrionRose
                        else -> ExpressiveTokens.OrionBlue
                    }
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(heroBg)
                        .padding(18.dp)
                ) {
                    OrionSpinner(
                        polygon = OrionShapes.Cookie12Sided,
                        color = heroFg.copy(alpha = 0.08f),
                        size = 104.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 20.dp, y = 24.dp)
                    )
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .background(heroFg.copy(alpha = 0.16f), OrionShapes.Cookie9Shape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (session.isIncoming) Icons.Outlined.Download else Icons.Outlined.Upload,
                                        contentDescription = null,
                                        tint = heroFg,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = if (session.isIncoming) stringResource(R.string.transfer_receiving_from, session.peer.alias) else stringResource(R.string.transfer_sending_to, session.peer.alias),
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = heroFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when (session.status) {
                                            TransferStatus.INITIALIZING -> stringResource(R.string.transfer_status_connecting)
                                            TransferStatus.WAITING_ACCEPT -> stringResource(R.string.transfer_status_waiting)
                                            TransferStatus.IN_PROGRESS -> stringResource(
                                                R.string.transfer_status_transferring,
                                                session.currentFileIndex + 1,
                                                session.files.size
                                            )
                                            TransferStatus.COMPLETED -> stringResource(R.string.transfer_status_completed)
                                            TransferStatus.FAILED -> session.errorMessage ?: stringResource(R.string.transfer_status_failed)
                                            TransferStatus.REJECTED -> stringResource(R.string.transfer_status_declined)
                                            TransferStatus.CANCELLED -> stringResource(R.string.transfer_status_cancelled)
                                        },
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 12.5.sp,
                                        color = heroFg.copy(alpha = 0.85f)
                                    )
                                }
                            }

                            val btnLabel = if (session.status == TransferStatus.IN_PROGRESS || session.status == TransferStatus.WAITING_ACCEPT) {
                                stringResource(R.string.cancel)
                            } else {
                                stringResource(R.string.done_action)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(heroFg.copy(alpha = 0.16f))
                                    .clickable {
                                        if (session.status == TransferStatus.IN_PROGRESS || session.status == TransferStatus.WAITING_ACCEPT) {
                                            onAction(AppAction.NearbyShareAction.CancelTransfer)
                                        } else {
                                            onAction(AppAction.NearbyShareAction.DismissTransfer)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = btnLabel,
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = heroFg
                                )
                            }
                        }

                        if (session.status == TransferStatus.IN_PROGRESS) {
                            Spacer(modifier = Modifier.height(14.dp))
                            val animatedProgress by animateFloatAsState(
                                targetValue = session.progress,
                                animationSpec = if (reduced) snap() else ExpressiveMotion.FastTween,
                                label = "transfer_progress"
                            )
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape),
                                color = heroFg,
                                trackColor = heroFg.copy(alpha = 0.2f)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val transferred = Formatter.formatFileSize(context, session.bytesTransferred)
                                val total = Formatter.formatFileSize(context, session.totalBytes)
                                Text(
                                    text = "$transferred / $total",
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 11.5.sp,
                                    color = heroFg.copy(alpha = 0.85f)
                                )
                                if (session.speedBytesPerSec > 0) {
                                    Text(
                                        text = "${Formatter.formatFileSize(context, session.speedBytesPerSec)}/s",
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 11.5.sp,
                                        color = heroFg.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Radar Card
        item(key = "radar_card") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.container)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(28.dp))
            ) {
                RadarCanvas(
                    localAlias = localAlias,
                    peers = state.nearbyPeers,
                    onPeerClick = { peer ->
                        if (state.stagedNearbyFiles.isEmpty()) {
                            filePicker.launch("*/*")
                        } else {
                            onAction(AppAction.NearbyShareAction.SendToPeer(peer))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(276.dp)
                )
            }
        }

        // Staged files or Choose files + Receive toggle (segmented card pair!)
        item(key = "controls_deck") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Top segment: Staged files / Choose files
                val topShape = orionSegmentedShape(0, 2)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(topShape)
                        .background(colors.container)
                        .border(0.5.dp, colors.line.copy(alpha = colors.lineAlpha * 0.7f), topShape)
                        .padding(16.dp)
                ) {
                    if (state.stagedNearbyFiles.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.staged_files, state.stagedNearbyFiles.size),
                                fontFamily = LocalAppFont.current,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { filePicker.launch("*/*") }) {
                                    Text(stringResource(R.string.add_action), color = colors.accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                TextButton(onClick = { onAction(AppAction.NearbyShareAction.ClearStagedFiles) }) {
                                    Text(stringResource(R.string.clear_action), color = colors.muted, fontSize = 12.5.sp)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(state.stagedNearbyFiles, key = { it.path }) { fileItem ->
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.card)
                                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = fileItem.name,
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 12.sp,
                                        color = colors.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 140.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.common_remove),
                                        tint = colors.muted,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { onAction(AppAction.NearbyShareAction.RemoveStagedFile(fileItem)) }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.send_nearby_hint),
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            color = colors.accent
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                OrionTonalIcon(
                                    icon = Icons.Outlined.UploadFile,
                                    accent = ExpressiveTokens.OrionBlue,
                                    size = 44.dp,
                                    shape = OrionShapes.Cookie9Shape
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text(
                                        text = stringResource(R.string.send_files_to_send),
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.text
                                    )
                                    Text(
                                        text = stringResource(R.string.send_files_to_send_sub),
                                        fontFamily = LocalAppFont.current,
                                        fontSize = 12.5.sp,
                                        color = colors.muted
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Button(
                                onClick = { filePicker.launch("*/*") },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.ink
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_choose),
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Bottom segment: Receive toggle
                val bottomShape = orionSegmentedShape(1, 2)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(bottomShape)
                        .background(colors.container)
                        .border(0.5.dp, colors.line.copy(alpha = colors.lineAlpha * 0.7f), bottomShape)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        OrionTonalIcon(
                            icon = Icons.Outlined.PhoneAndroid,
                            accent = ExpressiveTokens.OrionTeal,
                            size = 44.dp,
                            shape = OrionShapes.Cookie9Shape
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.send_receive_files),
                                fontFamily = LocalAppFont.current,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text
                            )
                            Text(
                                text = if (state.isNearbyReceiving) stringResource(R.string.send_visible_to_nearby) else stringResource(R.string.send_hidden_from_radar),
                                fontFamily = LocalAppFont.current,
                                fontSize = 12.5.sp,
                                color = colors.muted
                            )
                        }
                    }

                    ExpressiveSwitch(
                        checked = state.isNearbyReceiving,
                        onCheckedChange = { onAction(AppAction.NearbyShareAction.ToggleReceive(it)) }
                    )
                }
            }
        }

        // Nearby Devices Header
        item(key = "peers_header") {
            OrionSectionHeader(
                title = stringResource(R.string.nearby_devices, state.nearbyPeers.size),
                subtitle = if (state.nearbyPeers.isEmpty()) stringResource(R.string.send_protocol_hint) else stringResource(R.string.send_tap_device)
            )
        }

        if (state.nearbyPeers.isEmpty()) {
            item(key = "peers_empty") {
                OrionInfoCard(
                    icon = if (state.isNearbyReceiving) Icons.Outlined.WifiTethering else Icons.Outlined.WifiOff,
                    title = if (state.isNearbyReceiving) stringResource(R.string.send_searching) else stringResource(R.string.send_receiving_off),
                    body = stringResource(R.string.send_searching_body),
                    accent = if (state.isNearbyReceiving) ExpressiveTokens.OrionPurple else ExpressiveTokens.OrionAmber,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        } else {
            val totalPeers = state.nearbyPeers.size
            item(key = "peers_list") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    state.nearbyPeers.forEachIndexed { idx, peer ->
                        val shape = orionSegmentedShape(idx, totalPeers)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(colors.container)
                                .border(0.5.dp, colors.line.copy(alpha = colors.lineAlpha * 0.7f), shape)
                                .clickable {
                                    if (state.stagedNearbyFiles.isEmpty()) {
                                        filePicker.launch("*/*")
                                    } else {
                                        onAction(AppAction.NearbyShareAction.SendToPeer(peer))
                                    }
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OrionTonalIcon(
                                icon = getDeviceIcon(peer.deviceType),
                                accent = ExpressiveTokens.OrionAmber,
                                size = 44.dp,
                                shape = OrionShapes.Cookie6Shape
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.alias,
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${peer.deviceModel ?: peer.deviceType} · ${peer.ip}",
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 12.sp,
                                    color = colors.muted
                                )
                            }

                            Button(
                                onClick = {
                                    if (state.stagedNearbyFiles.isEmpty()) {
                                        filePicker.launch("*/*")
                                    } else {
                                        onAction(AppAction.NearbyShareAction.SendToPeer(peer))
                                    }
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.ink
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_send),
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 12.5.sp,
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

private val radarRingFractions = floatArrayOf(0.34f, 0.67f, 1f)

@Composable
private fun RadarCanvas(
    localAlias: String,
    peers: List<NearbyPeer>,
    onPeerClick: (NearbyPeer) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val reduceMotion = LocalReducedMotion.current

    val pulseProgressState: State<Float>? = if (reduceMotion) {
        null
    } else {
        val pulseTransition = rememberInfiniteTransition(label = "pulse")
        pulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse_progress"
        )
    }

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val width = maxWidth
        val height = maxHeight

        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = min(size.width, size.height) * 0.44f
            val ringStroke = 1.dp.toPx()
            val ringColor = colors.line.copy(alpha = colors.lineAlpha * 1.6f)

            for (fraction in radarRingFractions) {
                drawCircle(
                    color = ringColor,
                    radius = maxR * fraction,
                    center = center,
                    style = Stroke(width = ringStroke)
                )
            }

            if (!reduceMotion && pulseProgressState != null) {
                val pulseProgress = pulseProgressState.value
                val pulseRadius = maxR * pulseProgress
                val pulseAlpha = (1f - pulseProgress) * 0.28f
                drawCircle(
                    color = colors.accent.copy(alpha = pulseAlpha),
                    radius = pulseRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .background(colors.accent, OrionShapes.Cookie9Shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = localAlias,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.card.copy(alpha = 0.85f))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
                    .widthIn(max = 140.dp),
                textAlign = TextAlign.Center
            )
        }

        peers.forEachIndexed { index, peer ->
            val angleDeg = (index * (360f / maxOf(peers.size, 1)) - 60f)
            val angleRad = Math.toRadians(angleDeg.toDouble())
            val ringFraction = if (index % 2 == 0) 0.66f else 0.88f

            val maxRVal = min(width.value, height.value) * 0.44f
            val offsetX = (cos(angleRad) * (maxRVal * ringFraction)).dp
            val offsetY = (sin(angleRad) * (maxRVal * ringFraction)).dp

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset(x = offsetX, y = offsetY)
                    .clickable { onPeerClick(peer) }
            ) {
                OrionTonalIcon(
                    icon = getDeviceIcon(peer.deviceType),
                    accent = ExpressiveTokens.OrionAmber,
                    size = 40.dp,
                    shape = OrionShapes.Cookie6Shape
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = peer.alias,
                    fontFamily = LocalAppFont.current,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.card.copy(alpha = 0.9f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .widthIn(max = 80.dp),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun getDeviceIcon(deviceType: String): ImageVector {
    return when (deviceType.lowercase()) {
        "desktop", "web", "server" -> Icons.Outlined.Computer
        "tablet" -> Icons.Outlined.Tablet
        else -> Icons.Outlined.PhoneAndroid
    }
}
