package com.filo.filemanager.ui.expressive

import com.filo.filemanager.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.ui.theme.LocalAppFont

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewCloudConnectionSheet(
    onDismissRequest: () -> Unit,
    onConnectGoogleDrive: () -> Unit,
    onConnectMega: () -> Unit,
    onConnectDropbox: () -> Unit,
    onConnectNextcloud: () -> Unit,
    onConnectWebDav: () -> Unit,
    onConnectSftp: () -> Unit,
    onConnectFtp: () -> Unit,
    onConnectSmb: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = ExpressiveTheme.colors

    val options = listOf(
        CloudOption("Mega", Icons.Outlined.Cloud, ExpressiveColors.OrionRose) {
            onDismissRequest(); onConnectMega()
        },
        CloudOption("Dropbox", Icons.Outlined.Cloud, ExpressiveColors.OrionBlue) {
            onDismissRequest(); onConnectDropbox()
        },
        CloudOption("Nextcloud", Icons.Outlined.CloudSync, ExpressiveColors.OrionSky) {
            onDismissRequest(); onConnectNextcloud()
        },
        CloudOption("WebDAV", Icons.Outlined.Http, ExpressiveColors.OrionPurple) {
            onDismissRequest(); onConnectWebDav()
        },
        CloudOption("SFTP", Icons.Outlined.Security, ExpressiveColors.OrionGreen) {
            onDismissRequest(); onConnectSftp()
        },
        CloudOption("FTP", Icons.Outlined.FolderShared, ExpressiveColors.OrionTeal) {
            onDismissRequest(); onConnectFtp()
        },
        CloudOption("SMB", Icons.Outlined.Dns, ExpressiveColors.OrionIndigo) {
            onDismissRequest(); onConnectSmb()
        },
        CloudOption("Google", Icons.Outlined.Cloud, ExpressiveColors.OrionAmber) {
            onDismissRequest(); onConnectGoogleDrive()
        }
    )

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
                title = stringResource(R.string.new_cloud_title),
                subtitle = stringResource(R.string.new_cloud_sub),
                icon = Icons.Outlined.CloudQueue,
                accent = ExpressiveColors.OrionBlue
            )

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    options.take(4).forEachIndexed { idx, option ->
                        CloudOptionTile(option = option, blobIndex = idx, modifier = Modifier.weight(1f))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    options.drop(4).take(4).forEachIndexed { idx, option ->
                        CloudOptionTile(option = option, blobIndex = idx + 4, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class CloudOption(
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit
)

@Composable
private fun CloudOptionTile(
    option: CloudOption,
    blobIndex: Int,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val (tonalBg, tonalFg) = orionTonal(option.accent)
    val shape = RoundedPolygonShape(OrionShapes.BlobPolygons[blobIndex % OrionShapes.BlobPolygons.size])

    Column(
        modifier = modifier
            .orionSpringClick(RoundedCornerShape(16.dp), onClick = option.onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .background(tonalBg, shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = option.icon,
                contentDescription = option.title,
                tint = tonalFg,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = option.title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = LocalAppFont.current,
            color = colors.text,
            maxLines = 1
        )
    }
}
