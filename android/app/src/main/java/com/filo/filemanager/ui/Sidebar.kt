package com.filo.filemanager.ui

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppState
import com.filo.filemanager.R
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.OrionShapes
import com.filo.filemanager.ui.expressive.orionSpringClick
import com.filo.filemanager.ui.expressive.orionTonal
import com.filo.filemanager.ui.theme.LocalAppFont
import java.util.Locale

@Composable
fun Sidebar(
    state: AppState,
    currentLocation: String,
    onLocationSelected: (String) -> Unit,
    cornerRoundness: Float,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val totalGb = state.storageTotalGb.coerceAtLeast(1f)
    val usedGb = (totalGb - state.storageFreeGb).coerceIn(0f, totalGb)
    val usedFraction = (usedGb / totalGb).coerceIn(0f, 1f)
    val pct = (usedFraction * 100f).toInt()
    val freeText = String.format(Locale.US, "%.1f GB free", state.storageFreeGb)
    val usedText = String.format(Locale.US, "%.1f GB", usedGb)
    val totalText = String.format(Locale.US, "%.0f GB", totalGb)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.7f))
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(colors.accent, OrionShapes.Cookie9Shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = colors.ink, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.app_name_title),
                        fontFamily = LocalAppFont.current,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.text
                    )
                    Text(
                        "v${com.filo.filemanager.BuildConfig.VERSION_NAME}",
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent
                    )
                }
                Text(
                    stringResource(R.string.app_subtitle),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = colors.muted
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NavButton("Home", "home", Icons.Default.Home, currentLocation, cornerRoundness) { haptics.tap(); onLocationSelected(it) }
            NavButton("Browse", Environment.getExternalStorageDirectory().absolutePath, Icons.Default.Folder, currentLocation, cornerRoundness) { haptics.tap(); onLocationSelected(it) }
            NavButton("Send", "send", Icons.Default.SwapHoriz, currentLocation, cornerRoundness) { haptics.tap(); onLocationSelected(it) }
        }

        Spacer(modifier = Modifier.weight(1f))

        val (sbBg, sbFg) = orionTonal(ExpressiveTokens.OrionBlue)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(sbBg)
                .padding(16.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    stringResource(R.string.device_storage_label),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = sbFg
                )
                Text(
                    stringResource(R.string.storage_percentage, pct),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = sbFg
                )
            }
            LinearProgressIndicator(
                progress = { usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .height(8.dp)
                    .clip(CircleShape),
                color = sbFg,
                trackColor = sbFg.copy(alpha = 0.22f)
            )
            Text(
                "$freeText · $usedText / $totalText",
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = sbFg.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
fun NavButton(
    label: String,
    id: String,
    icon: ImageVector,
    currentId: String,
    @Suppress("UNUSED_PARAMETER") cornerRoundness: Float,
    onSelect: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val active = if (id == "drive") {
        currentId == "drive" || currentId.startsWith("drive_id:") ||
            currentId == "mega" || currentId.startsWith("mega_id:") ||
            currentId == "dropbox" || currentId.startsWith("dropbox_id:")
    } else if (id.startsWith("/")) {
        currentId.startsWith("/")
    } else {
        currentId == id
    }
    val bg = if (active) colors.accent else Color.Transparent
    val fg = if (active) colors.ink else colors.muted
    val shape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .orionSpringClick(shape) { onSelect(id) }
            .background(bg, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(21.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            label,
            fontFamily = LocalAppFont.current,
            fontSize = 14.5.sp,
            color = fg,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
