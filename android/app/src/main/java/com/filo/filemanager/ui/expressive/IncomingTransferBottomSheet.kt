package com.filo.filemanager.ui.expressive

import android.text.format.Formatter
import com.filo.filemanager.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.localsend.IncomingTransferRequest
import com.filo.filemanager.ui.theme.LocalAppFont

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingTransferBottomSheet(
    request: IncomingTransferRequest,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val totalSizeFormatted = Formatter.formatFileSize(context, request.totalBytes)

    val deviceIcon = when (request.sender.deviceType?.lowercase()) {
        "desktop", "web" -> Icons.Outlined.Computer
        "tablet" -> Icons.Outlined.Tablet
        else -> Icons.Outlined.PhoneAndroid
    }

    ModalBottomSheet(
        onDismissRequest = onDecline,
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
                title = stringResource(R.string.transfer_incoming),
                subtitle = "${request.sender.alias} · ${request.senderIp}",
                icon = deviceIcon,
                accent = ExpressiveColors.OrionTeal
            )

            Spacer(modifier = Modifier.height(10.dp))

            OrionInfoCard(
                icon = Icons.Outlined.Download,
                title = "${request.files.size} file${if (request.files.size > 1) "s" else ""} ($totalSizeFormatted)",
                body = stringResource(R.string.transfer_save_to),
                accent = ExpressiveColors.OrionTeal,
                modifier = Modifier.padding(horizontal = 24.dp)
            )

            if (request.files.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(request.files) { index, file ->
                        val shape = orionSegmentedShape(index, request.files.size, outerRadius = 18.dp, innerRadius = 6.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(colors.card)
                                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = colors.muted,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = file.fileName,
                                fontFamily = LocalAppFont.current,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = Formatter.formatFileSize(context, file.size),
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.5.sp,
                                color = colors.muted
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onDecline,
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
                        text = stringResource(R.string.transfer_decline),
                        fontFamily = LocalAppFont.current,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Button(
                    onClick = onAccept,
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
                        text = stringResource(R.string.transfer_accept),
                        fontFamily = LocalAppFont.current,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
