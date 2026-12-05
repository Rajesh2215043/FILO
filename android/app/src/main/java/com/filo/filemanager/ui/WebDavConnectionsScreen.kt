package com.filo.filemanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppAction
import com.filo.filemanager.ConnectionStatus
import com.filo.filemanager.R
import com.filo.filemanager.WebDavState
import com.filo.filemanager.data.webdav.WebDavConnection
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebDavConnectionsDialog(
    state: WebDavState,
    onAction: (AppAction) -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val colors = ExpressiveTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val webdavConnections = remember(state.savedConnections) {
        state.savedConnections.filter { !it.isNextcloud }
    }
    var showAddForm by remember { mutableStateOf(webdavConnections.isEmpty()) }

    if (showAddForm) {
        WebDavFormDialog(
            onSave = { connection, password ->
                onAction(AppAction.WebDavAction.AddConnection(connection, password))
                showAddForm = false
                onDismiss()
            },
            onDismiss = {
                if (webdavConnections.isEmpty()) {
                    onDismiss()
                } else {
                    showAddForm = false
                }
            }
        )
    } else {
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
                    title = stringResource(R.string.conn_webdav_title),
                    subtitle = "${webdavConnections.size} saved connections",
                    icon = Icons.Outlined.CloudSync,
                    accent = ExpressiveColors.OrionPurple
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 380.dp)
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(
                        items = webdavConnections,
                        key = { _, conn -> conn.id }
                    ) { index, conn ->
                        WebDavConnectionItem(
                            connection = conn,
                            index = index,
                            totalCount = webdavConnections.size,
                            isActive = conn.id == state.activeConnectionId,
                            status = state.connectionStatus,
                            onClick = {
                                onAction(AppAction.WebDavAction.Connect(conn.id))
                                onDismiss()
                            },
                            onDelete = { onAction(AppAction.WebDavAction.DeleteConnection(conn.id)) },
                            onStop = { onAction(AppAction.WebDavAction.Disconnect(conn.id)) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            haptics.tap()
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.card,
                            contentColor = colors.text
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.close),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = LocalAppFont.current
                        )
                    }

                    Button(
                        onClick = {
                            haptics.tap()
                            showAddForm = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.ink
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.new_connection),
                            fontSize = 15.sp,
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
fun WebDavConnectionItem(
    connection: WebDavConnection,
    isActive: Boolean,
    status: ConnectionStatus,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onStop: () -> Unit,
    index: Int = 0,
    totalCount: Int = 1
) {
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val colors = ExpressiveTheme.colors
    var showMenu by remember { mutableStateOf(false) }
    val shape = orionSegmentedShape(index, totalCount, outerRadius = 20.dp, innerRadius = 6.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .orionSpringClick(shape, onClick = onClick)
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrionTonalIcon(
                icon = Icons.Outlined.CloudSync,
                accent = if (isActive) colors.accent else ExpressiveColors.OrionPurple,
                size = 40.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = connection.displayName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = LocalAppFont.current,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = connection.serverUrl,
                    fontSize = 12.sp,
                    fontFamily = LocalAppFont.current,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isActive) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when (status) {
                                ConnectionStatus.Connected -> ExpressiveColors.OrionGreen
                                ConnectionStatus.Error -> ExpressiveColors.OrionRose
                                else -> colors.muted
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Box {
                IconButton(onClick = { haptics.tap(); showMenu = true }) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.more_options),
                        tint = colors.muted
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = colors.container,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    if (isActive) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.stop_connection), fontFamily = LocalAppFont.current, color = colors.text) },
                            onClick = {
                                showMenu = false
                                onStop()
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.connect_action), fontFamily = LocalAppFont.current, color = colors.text) },
                            onClick = {
                                showMenu = false
                                onClick()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete_label), color = ExpressiveColors.OrionRose, fontFamily = LocalAppFont.current) },
                        onClick = {
                            haptics.delete()
                            showMenu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebDavFormDialog(
    onSave: (WebDavConnection, String) -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val colors = ExpressiveTheme.colors
    val focusManager = LocalFocusManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var displayName by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var allowSelfSigned by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.card,
        unfocusedContainerColor = colors.card,
        focusedBorderColor = colors.accent,
        unfocusedBorderColor = colors.line.copy(alpha = colors.lineAlpha),
        focusedTextColor = colors.text,
        unfocusedTextColor = colors.text,
        focusedLabelColor = colors.accent,
        unfocusedLabelColor = colors.muted
    )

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
                .imePadding()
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
                title = stringResource(R.string.conn_add_webdav),
                subtitle = stringResource(R.string.conn_add_webdav_sub),
                icon = Icons.Outlined.CloudSync,
                accent = ExpressiveColors.OrionPurple
            )

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (error != null) {
                    Text(
                        text = error!!,
                        color = ExpressiveColors.OrionRose,
                        fontSize = 12.5.sp,
                        fontFamily = LocalAppFont.current
                    )
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(stringResource(R.string.display_name_hint), fontFamily = LocalAppFont.current) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text(stringResource(R.string.conn_server_url), fontFamily = LocalAppFont.current) },
                    placeholder = { Text("https://example.com/dav/", fontFamily = LocalAppFont.current, color = colors.muted.copy(alpha = 0.6f)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(18.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.username_label), fontFamily = LocalAppFont.current) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.password_label), fontFamily = LocalAppFont.current) },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                tint = colors.muted
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.card)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.conn_allow_self_signed),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = LocalAppFont.current,
                        color = colors.text
                    )
                    ExpressiveSwitch(checked = allowSelfSigned, onCheckedChange = { allowSelfSigned = it })
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        haptics.tap()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.card,
                        contentColor = colors.text
                    )
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = LocalAppFont.current
                    )
                }

                Button(
                    onClick = {
                        haptics.tap()
                        focusManager.clearFocus()
                        if (serverUrl.isBlank() || username.isBlank() || password.isBlank()) {
                            error = "Please fill in all required fields"
                            return@Button
                        }
                        val url = if (serverUrl.startsWith("http")) serverUrl else "http://$serverUrl"
                        val connection = WebDavConnection(
                            id = UUID.randomUUID().toString(),
                            displayName = displayName.ifBlank { url.substringAfter("://").trimEnd('/') },
                            serverUrl = url,
                            username = username,
                            isNextcloud = false,
                            allowSelfSignedCert = allowSelfSigned
                        )
                        onSave(connection, password)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.ink
                    )
                ) {
                    Text(
                        text = stringResource(R.string.connect_action),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = LocalAppFont.current
                    )
                }
            }
        }
    }
}
