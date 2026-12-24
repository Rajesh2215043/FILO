package com.filo.filemanager.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.filo.filemanager.R
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.OrionChoicePill
import com.filo.filemanager.ui.expressive.orionSegmentedShape
import com.filo.filemanager.ui.theme.LocalAppFont

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchRenameDialog(
    initialBaseName: String,
    initialExtension: String,
    selectedFileNames: List<String>,
    @Suppress("UNUSED_PARAMETER") cornerRoundness: Float,
    onDismiss: () -> Unit,
    onRename: (String, String, Int, Int, Boolean, String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    var baseName by remember { mutableStateOf(initialBaseName) }
    var extension by remember { mutableStateOf(initialExtension) }
    var startNumberStr by remember { mutableStateOf("1") }
    var paddingStr by remember { mutableStateOf("0") }
    var isPrefix by remember { mutableStateOf(false) }
    var numberingStyle by remember { mutableStateOf("None") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(28.dp),
            color = colors.container,
            border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.batch_rename_title),
                    fontFamily = LocalAppFont.current,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.batch_rename_live_preview),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.muted,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    val pad = paddingStr.toIntOrNull() ?: 0
                    val previewNames = selectedFileNames.take(4)
                    var currentStart = startNumberStr.toIntOrNull() ?: 1

                    previewNames.forEachIndexed { idx, _ ->
                        val numString = currentStart.toString()
                        val paddedNumStr = if (pad > numString.length) {
                            "0".repeat(pad - numString.length) + numString
                        } else {
                            numString
                        }
                        val numberStr = when (numberingStyle) {
                            "None" -> ""
                            "(1)" -> "($paddedNumStr)"
                            "0001" -> paddedNumStr
                            else -> paddedNumStr
                        }
                        val newNameBuilder = StringBuilder()
                        if (numberingStyle != "None" && isPrefix) {
                            newNameBuilder.append(numberStr)
                            if (numberingStyle == "0001") newNameBuilder.append("_") else newNameBuilder.append(" ")
                        }
                        newNameBuilder.append(baseName)
                        if (numberingStyle != "None" && !isPrefix) {
                            if (numberingStyle == "0001") newNameBuilder.append("_") else newNameBuilder.append(" ")
                            newNameBuilder.append(numberStr)
                        }
                        if (extension.isNotEmpty()) {
                            newNameBuilder.append(".").append(extension.removePrefix("."))
                        }
                        val rowShape = orionSegmentedShape(idx, previewNames.size, outerRadius = 16.dp, innerRadius = 5.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(colors.card)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = newNameBuilder.toString().trim(),
                                fontFamily = LocalAppFont.current,
                                fontSize = 13.sp,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        currentStart++
                    }
                    if (selectedFileNames.size > 4) {
                        Text(
                            text = stringResource(R.string.batch_rename_more_files, selectedFileNames.size - 4),
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.5.sp,
                            color = colors.muted,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = baseName,
                        onValueChange = { baseName = it },
                        label = { Text(stringResource(R.string.base_name_label)) },
                        modifier = Modifier.weight(2f),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.line.copy(alpha = 0.5f),
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text
                        )
                    )
                    OutlinedTextField(
                        value = extension,
                        onValueChange = { extension = it },
                        label = { Text(stringResource(R.string.file_type_label)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.line.copy(alpha = 0.5f),
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text
                        )
                    )
                }

                Text(
                    stringResource(R.string.numbering_style_label),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.muted
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf("None", "(1)", "0001").forEach { style ->
                        OrionChoicePill(
                            selected = numberingStyle == style,
                            label = style,
                            onClick = { haptics.tap(); numberingStyle = style }
                        )
                    }
                }

                if (numberingStyle != "None") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startNumberStr,
                            onValueChange = { startNumberStr = it },
                            label = { Text(stringResource(R.string.starts_from_label)) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.line.copy(alpha = 0.5f),
                                focusedTextColor = colors.text,
                                unfocusedTextColor = colors.text
                            )
                        )
                        OutlinedTextField(
                            value = paddingStr,
                            onValueChange = { paddingStr = it },
                            label = { Text(stringResource(R.string.leading_zeros_label)) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.line.copy(alpha = 0.5f),
                                focusedTextColor = colors.text,
                                unfocusedTextColor = colors.text
                            )
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OrionChoicePill(
                            selected = isPrefix,
                            label = stringResource(R.string.prefix_label),
                            onClick = { haptics.tap(); isPrefix = true }
                        )
                        OrionChoicePill(
                            selected = !isPrefix,
                            label = stringResource(R.string.suffix_label),
                            onClick = { haptics.tap(); isPrefix = false }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${selectedFileNames.size} selected",
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
                        }
                        Button(
                            onClick = {
                                val pad = paddingStr.toIntOrNull() ?: 0
                                val start = startNumberStr.toIntOrNull() ?: 1
                                onRename(baseName, extension, pad, start, isPrefix, numberingStyle)
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                        ) {
                            Text(stringResource(R.string.rename_action), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
