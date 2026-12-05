package com.filo.filemanager.ui.expressive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.filo.filemanager.R
import com.filo.filemanager.ui.theme.LocalAppFont

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateBottomSheet(
    onDismissRequest: () -> Unit,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onAddCloud: () -> Unit,
    onReceive: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = ExpressiveTheme.colors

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
                .padding(bottom = 26.dp)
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
                title = stringResource(R.string.create_title),
                subtitle = stringResource(R.string.create_sheet_sub),
                icon = Icons.Outlined.AddCircleOutline,
                accent = colors.accent
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CreateTileItem(
                    title = stringResource(R.string.new_folder),
                    icon = Icons.Outlined.CreateNewFolder,
                    accent = ExpressiveColors.OrionAmber,
                    blobIndex = 0,
                    onClick = {
                        onDismissRequest()
                        onNewFolder()
                    }
                )
                CreateTileItem(
                    title = stringResource(R.string.new_file),
                    icon = Icons.AutoMirrored.Outlined.NoteAdd,
                    accent = ExpressiveColors.OrionBlue,
                    blobIndex = 1,
                    onClick = {
                        onDismissRequest()
                        onNewFile()
                    }
                )
                CreateTileItem(
                    title = stringResource(R.string.add_cloud),
                    icon = Icons.Outlined.CloudUpload,
                    accent = ExpressiveColors.OrionPurple,
                    blobIndex = 2,
                    onClick = {
                        onDismissRequest()
                        onAddCloud()
                    }
                )
                CreateTileItem(
                    title = stringResource(R.string.receive_action),
                    icon = Icons.AutoMirrored.Outlined.Send,
                    accent = ExpressiveColors.OrionTeal,
                    blobIndex = 3,
                    onClick = {
                        onDismissRequest()
                        onReceive()
                    }
                )
            }
        }
    }
}

@Composable
private fun CreateTileItem(
    title: String,
    icon: ImageVector,
    accent: Color,
    blobIndex: Int,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val (tonalBg, tonalFg) = orionTonal(accent)
    val shape = RoundedPolygonShape(OrionShapes.BlobPolygons[blobIndex % OrionShapes.BlobPolygons.size])

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .orionSpringClick(RoundedCornerShape(18.dp), onClick = onClick)
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(tonalBg, shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = tonalFg,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            fontFamily = LocalAppFont.current,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.text
        )
    }
}
