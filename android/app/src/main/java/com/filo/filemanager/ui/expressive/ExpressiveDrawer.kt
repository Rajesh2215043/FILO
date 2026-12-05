package com.filo.filemanager.ui.expressive

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.BuildConfig
import com.filo.filemanager.R
import com.filo.filemanager.ui.theme.LocalAppFont
import java.util.Locale

/**
 * Orion-styled Navigation Drawer:
 * - Clean Dusk surface with subtle hairline border
 * - Hero Brand Card with rotating Cookie12Sided watermark & live free storage badge
 * - Expandable Cloud & Network connection chips with live status indicators
 * - Segmented action list (Cleaner, Dual Pane, Settings)
 */
@Composable
fun ExpressiveDrawerContent(
    state: AppState,
    onAction: (AppAction) -> Unit,
    onCloseDrawer: () -> Unit,
    onConnectGoogleDrive: () -> Unit,
    onConnectMega: () -> Unit,
    onConnectDropbox: () -> Unit,
    onConnectNextcloud: () -> Unit,
    onConnectWebDav: () -> Unit,
    onConnectSftp: () -> Unit,
    onConnectFtp: () -> Unit,
    onConnectSmb: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    var connectionsExpanded by remember { mutableStateOf(true) }
    val drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)

    val connectedCount = remember(
        state.isGoogleDriveAuthenticated,
        state.isMegaAuthenticated,
        state.isDropboxAuthenticated,
        state.smbState.savedConnections.size,
        state.ftpState.savedConnections.size,
        state.sftpState.savedConnections.size,
        state.webDavState.savedConnections.size
    ) {
        (if (state.isGoogleDriveAuthenticated) 1 else 0) +
            (if (state.isMegaAuthenticated) 1 else 0) +
            (if (state.isDropboxAuthenticated) 1 else 0) +
            state.smbState.savedConnections.size +
            state.ftpState.savedConnections.size +
            state.sftpState.savedConnections.size +
            state.webDavState.savedConnections.size
    }

    ModalDrawerSheet(
        drawerContainerColor = colors.bg,
        drawerContentColor = colors.text,
        drawerShape = drawerShape,
        modifier = modifier
            .fillMaxHeight()
            .widthIn(max = 340.dp)
            .fillMaxWidth(0.86f)
            .clip(drawerShape)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), drawerShape)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .windowInsetsPadding(WindowInsets.statusBars)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar: version pill + circular close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.card)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.muted
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .orionSpringClick(CircleShape, onClick = onCloseDrawer)
                        .background(colors.card, CircleShape)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.drawer_close),
                        tint = colors.text,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            // Hero Brand Card (Orion Bento style)
            val (brandBg, brandFg) = orionTonal(ExpressiveTokens.OrionBlue)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .clipToBounds()
                    .background(brandBg)
                    .padding(18.dp)
            ) {
                OrionSpinner(
                    polygon = OrionShapes.Cookie12Sided,
                    color = brandFg.copy(alpha = 0.11f),
                    size = 128.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 32.dp, y = 32.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(brandFg.copy(alpha = 0.15f), OrionShapes.Cookie9Shape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = brandFg,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "FILO",
                                fontFamily = LocalAppFont.current,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = brandFg
                            )
                            Text(
                                text = stringResource(R.string.drawer_tagline),
                                fontFamily = LocalAppFont.current,
                                fontSize = 12.5.sp,
                                color = brandFg.copy(alpha = 0.8f)
                            )
                        }
                    }

                    val freeText = String.format(Locale.US, "%.1f GB free", state.storageFreeGb)
                    val totalText = String.format(Locale.US, "%.0f GB", state.storageTotalGb)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(brandFg.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.drawer_storage_free, freeText, totalText),
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = brandFg
                        )
                    }
                }
            }

            // Connections Card (expandable to horizontally scrolling chips)
            val rotation by animateFloatAsState(
                targetValue = if (connectionsExpanded) 180f else 0f,
                animationSpec = if (reduced) androidx.compose.animation.core.snap() else tween(200),
                label = "chevron_rot"
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.container)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(24.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { connectionsExpanded = !connectionsExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OrionTonalIcon(
                            icon = Icons.Outlined.CloudSync,
                            accent = ExpressiveTokens.OrionTeal,
                            size = 40.dp,
                            shape = OrionShapes.Cookie9Shape
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.connections_content_desc),
                                fontFamily = LocalAppFont.current,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text
                            )
                            Text(
                                text = if (connectedCount > 0) stringResource(R.string.drawer_n_active, connectedCount) else stringResource(R.string.drawer_tap_link_drive),
                                fontFamily = LocalAppFont.current,
                                fontSize = 12.sp,
                                color = colors.muted
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.rotate(rotation)
                    )
                }

                AnimatedVisibility(visible = connectionsExpanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DrawerConnectionChip(stringResource(R.string.drawer_gdrive), state.isGoogleDriveAuthenticated, onConnectGoogleDrive)
                        DrawerConnectionChip("Mega", state.isMegaAuthenticated, onConnectMega)
                        DrawerConnectionChip("Dropbox", state.isDropboxAuthenticated, onConnectDropbox)
                        DrawerConnectionChip(
                            "Nextcloud",
                            state.webDavState.savedConnections.any { it.isNextcloud },
                            onConnectNextcloud
                        )
                        DrawerConnectionChip(
                            "WebDAV",
                            state.webDavState.savedConnections.any { !it.isNextcloud },
                            onConnectWebDav
                        )
                        DrawerConnectionChip("SFTP", state.sftpState.savedConnections.isNotEmpty(), onConnectSftp)
                        DrawerConnectionChip("FTP", state.ftpState.savedConnections.isNotEmpty(), onConnectFtp)
                        DrawerConnectionChip("SMB", state.smbState.savedConnections.isNotEmpty(), onConnectSmb)
                    }
                }
            }

            // Orion Segmented Action List
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val actions = listOf(
                    Triple(
                        stringResource(R.string.storage_cleaner_nav),
                        stringResource(R.string.drawer_free_up_space),
                        Triple(Icons.Outlined.CleaningServices, ExpressiveTokens.OrionGreen) {
                            onAction(AppAction.SetCleanerScreenVisible(true))
                            onCloseDrawer()
                        }
                    ),
                    Triple(
                        stringResource(R.string.settings_nav),
                        stringResource(R.string.settings_appearance_desc),
                        Triple(Icons.Outlined.Settings, ExpressiveTokens.OrionPurple) {
                            onAction(AppAction.SetShowSettingsScreen(true))
                            onCloseDrawer()
                        }
                    )
                )

                actions.forEachIndexed { idx, (title, subtitle, meta) ->
                    val shape = orionSegmentedShape(idx, actions.size, outerRadius = 22.dp, innerRadius = 6.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .orionSpringClick(shape, onClick = meta.third)
                            .background(colors.container, shape)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.8f), shape)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OrionTonalIcon(
                            icon = meta.first,
                            accent = meta.second,
                            size = 42.dp,
                            shape = OrionShapes.shapeOf(OrionShapes.BlobPolygons[idx % OrionShapes.BlobPolygons.size])
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                fontFamily = LocalAppFont.current,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                fontFamily = LocalAppFont.current,
                                fontSize = 12.sp,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.muted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerConnectionChip(
    name: String,
    connected: Boolean,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val bg = if (connected) colors.accent else colors.card
    val fg = if (connected) colors.ink else colors.text
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .orionSpringClick(shape, onClick = onClick)
            .background(bg, shape)
            .then(
                if (!connected) Modifier.border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
                else Modifier
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (connected) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(ExpressiveTokens.OrionGreen)
            )
        }
        Text(
            text = name,
            fontFamily = LocalAppFont.current,
            fontSize = 12.5.sp,
            fontWeight = if (connected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg
        )
    }
}
