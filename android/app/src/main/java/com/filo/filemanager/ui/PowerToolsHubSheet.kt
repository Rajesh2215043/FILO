package com.filo.filemanager.ui

import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.archive.EncryptedZipHelper
import com.filo.filemanager.server.WifiFileServer
import com.filo.filemanager.sync.*
import com.filo.filemanager.ui.expressive.ExpressiveColors
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private enum class PowerToolPage { MENU, WIFI, SYNC, ENCRYPTED_ZIP }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowerToolsHubSheet(
    onDismiss: () -> Unit,
    onOpenAnalyzer: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var page by remember { mutableStateOf(PowerToolPage.MENU) }
    var serverRunning by remember { mutableStateOf(WifiFileServer.currentInstance() != null) }
    var serverPin by remember { mutableStateOf(WifiFileServer.currentInstance()?.pin.orEmpty()) }
    val localIp = remember(serverRunning) { WifiFileServer.getLocalIpAddress(context) }

    var syncRules by remember { mutableStateOf(FolderSyncEngine.loadRules(context)) }
    var newRuleName by remember { mutableStateOf("Documents Backup") }
    var newRuleSrc by remember {
        mutableStateOf(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).absolutePath)
    }
    var newRuleDst by remember {
        mutableStateOf(File(Environment.getExternalStorageDirectory(), "FILO_Backups/Documents").absolutePath)
    }
    var newRuleMode by remember { mutableStateOf(SyncMode.ONE_WAY) }
    var newRuleSchedule by remember { mutableStateOf(SyncSchedule.DAILY) }
    var syncBusy by remember { mutableStateOf(false) }

    var zipName by remember { mutableStateOf("archive_${System.currentTimeMillis() % 10000}.zip") }
    var zipPassword by remember { mutableStateOf("") }
    var zipBusy by remember { mutableStateOf(false) }

    val zipFilesPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            zipBusy = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    val tmpDir = File(context.cacheDir, "zip_stage_${System.currentTimeMillis()}").apply { mkdirs() }
                    try {
                        val files = uris.mapIndexedNotNull { idx, uri ->
                            val name = "item_${idx + 1}"
                            val f = File(tmpDir, name)
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                FileOutputStream(f).use { output -> input.copyTo(output) }
                            }
                            if (f.exists() && f.length() > 0) f else null
                        }
                        val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        val outFile = File(dlDir, zipName.ifBlank { "filo_archive.zip" }.let { if (it.endsWith(".zip", true)) it else "$it.zip" })
                        EncryptedZipHelper.createZip(files, outFile, zipPassword.ifBlank { null })
                    } finally {
                        runCatching { tmpDir.deleteRecursively() }
                    }
                }
                zipBusy = false
                res.onSuccess {
                    Toast.makeText(context, "Created ${it.name} in Downloads", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(context, it.localizedMessage ?: "ZIP failed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val imagesToPdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val res = PdfToolsHelper.imagesToPdf(context, uris, "filo_images")
                res.onSuccess {
                    Toast.makeText(context, "Saved ${it.name} in Documents/FILO_PDF", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(context, it.localizedMessage ?: "Conversion failed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page != PowerToolPage.MENU) {
                    IconButton(onClick = { page = PowerToolPage.MENU }) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = colors.text)
                    }
                }
                Text(
                    text = when (page) {
                        PowerToolPage.MENU -> "Power Tools"
                        PowerToolPage.WIFI -> "Wi-Fi File Server"
                        PowerToolPage.SYNC -> "Folder Sync & Backup"
                        PowerToolPage.ENCRYPTED_ZIP -> "Create Encrypted ZIP"
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalAppFont.current,
                    color = colors.text
                )
            }

            when (page) {
                PowerToolPage.MENU -> {
                    PowerToolTile(Icons.Outlined.PieChart, "Space Analyzer", "Treemap & largest-first folder drill-down", ExpressiveColors.OrionPurple) {
                        onDismiss()
                        onOpenAnalyzer()
                    }
                    PowerToolTile(
                        Icons.Outlined.Wifi,
                        "Wi-Fi File Server",
                        if (serverRunning) "Running on ${localIp ?: "LAN"}:8080" else "Browse, upload & download from PC",
                        ExpressiveColors.OrionBlue
                    ) { page = PowerToolPage.WIFI }
                    PowerToolTile(
                        Icons.Outlined.Sync,
                        "Scheduled Folder Sync",
                        "${syncRules.size} backup rule(s) configured",
                        ExpressiveColors.OrionTeal
                    ) { page = PowerToolPage.SYNC }
                    PowerToolTile(
                        Icons.Outlined.Lock,
                        "Create Encrypted ZIP",
                        "Pack files with optional AES-256 password",
                        ExpressiveColors.OrionAmber
                    ) { page = PowerToolPage.ENCRYPTED_ZIP }
                    PowerToolTile(
                        Icons.Outlined.PictureAsPdf,
                        "Images to PDF",
                        "Combine selected photos into one PDF",
                        ExpressiveColors.OrionGreen
                    ) { imagesToPdfPicker.launch(arrayOf("image/*")) }
                }

                PowerToolPage.WIFI -> {
                    val url = "http://${localIp ?: "127.0.0.1"}:8080"
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.card)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (serverRunning) "Server Active" else "Server Stopped",
                            fontWeight = FontWeight.SemiBold,
                            color = if (serverRunning) ExpressiveColors.OrionGreen else colors.muted
                        )
                        if (serverRunning) {
                            Text(url, fontFamily = FontFamily.Monospace, fontSize = 15.sp, color = colors.text)
                            Text("PIN: $serverPin", fontFamily = FontFamily.Monospace, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.accent)
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(url))
                                Toast.makeText(context, "URL copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Text("Copy address")
                            }
                        } else {
                            Text("Open the shown address in any browser on the same Wi-Fi network.", fontSize = 12.5.sp, color = colors.muted)
                        }
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (serverRunning) ExpressiveColors.OrionRose else colors.accent
                        ),
                        onClick = {
                            if (serverRunning) {
                                WifiFileServer.stopServer()
                                serverRunning = false
                                serverPin = ""
                            } else {
                                runCatching {
                                    val srv = WifiFileServer.startServer(8080)
                                    serverRunning = true
                                    serverPin = srv.pin
                                }.onFailure {
                                    Toast.makeText(context, "Could not start server: ${it.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Text(if (serverRunning) "Stop Server" else "Start Wi-Fi Server")
                    }
                }

                PowerToolPage.SYNC -> {
                    syncRules.forEach { rule ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.card)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(rule.name, fontWeight = FontWeight.SemiBold, color = colors.text)
                                Text(rule.schedule.label, fontSize = 11.sp, color = colors.accent)
                            }
                            Text("${rule.sourcePath} → ${rule.destPath}", fontSize = 11.sp, color = colors.muted)
                            if (rule.lastSummary.isNotBlank()) {
                                Text("Last: ${rule.lastSummary}", fontSize = 11.sp, color = ExpressiveColors.OrionGreen)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(enabled = !syncBusy, onClick = {
                                    syncBusy = true
                                    scope.launch {
                                        val report = FolderSyncEngine.runSync(rule, dryRun = true)
                                        syncBusy = false
                                        Toast.makeText(context, "Preview: ${report.summary()}", Toast.LENGTH_LONG).show()
                                    }
                                }) { Text("Preview", fontSize = 12.sp) }
                                Button(enabled = !syncBusy, onClick = {
                                    syncBusy = true
                                    scope.launch {
                                        val report = FolderSyncEngine.runSync(rule, dryRun = false)
                                        val updated = syncRules.map {
                                            if (it.id == rule.id) it.copy(lastSyncMs = System.currentTimeMillis(), lastSummary = report.summary()) else it
                                        }
                                        syncRules = updated
                                        FolderSyncEngine.saveRules(context, updated)
                                        syncBusy = false
                                        Toast.makeText(context, "Synced: ${report.summary()}", Toast.LENGTH_LONG).show()
                                    }
                                }) { Text("Sync Now", fontSize = 12.sp) }
                                TextButton(onClick = {
                                    val updated = syncRules.filterNot { it.id == rule.id }
                                    syncRules = updated
                                    FolderSyncEngine.saveRules(context, updated)
                                }) { Text("Remove", color = ExpressiveColors.OrionRose, fontSize = 12.sp) }
                            }
                        }
                    }

                    HorizontalDivider()
                    Text("Add Sync Rule", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = colors.text)
                    OutlinedTextField(value = newRuleName, onValueChange = { newRuleName = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newRuleSrc, onValueChange = { newRuleSrc = it }, label = { Text("Source folder") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newRuleDst, onValueChange = { newRuleDst = it }, label = { Text("Destination folder") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SyncMode.entries.forEach { m ->
                            FilterChip(selected = newRuleMode == m, onClick = { newRuleMode = m }, label = { Text(if (m == SyncMode.ONE_WAY) "One-way" else "Mirror") })
                        }
                        FilterChip(
                            selected = newRuleSchedule == SyncSchedule.DAILY,
                            onClick = { newRuleSchedule = if (newRuleSchedule == SyncSchedule.DAILY) SyncSchedule.WEEKLY else SyncSchedule.DAILY },
                            label = { Text(newRuleSchedule.label) }
                        )
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (newRuleSrc.isNotBlank() && newRuleDst.isNotBlank()) {
                                val updated = syncRules + FolderSyncRule(
                                    name = newRuleName.ifBlank { "Backup" },
                                    sourcePath = newRuleSrc.trim(),
                                    destPath = newRuleDst.trim(),
                                    mode = newRuleMode,
                                    schedule = newRuleSchedule
                                )
                                syncRules = updated
                                FolderSyncEngine.saveRules(context, updated)
                                Toast.makeText(context, "Sync rule saved", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) { Text("Save Rule") }
                }

                PowerToolPage.ENCRYPTED_ZIP -> {
                    OutlinedTextField(value = zipName, onValueChange = { zipName = it }, label = { Text("Archive name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = zipPassword,
                        onValueChange = { zipPassword = it },
                        label = { Text("AES-256 Password (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        enabled = !zipBusy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { zipFilesPicker.launch(arrayOf("*/*")) }
                    ) {
                        if (zipBusy) ExpressiveCircularLoader(size = 16.dp, color = Color.White)
                        else Text("Select files & create ZIP in Downloads")
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun PowerToolTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = LocalAppFont.current, color = colors.text)
            Text(subtitle, fontSize = 12.sp, fontFamily = LocalAppFont.current, color = colors.muted)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.muted)
    }
}
