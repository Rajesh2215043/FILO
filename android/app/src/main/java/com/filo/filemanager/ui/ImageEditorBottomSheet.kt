package com.filo.filemanager.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

private enum class ImageOutputFormat(val label: String, val ext: String) {
    JPEG("JPEG", "jpg"),
    PNG("PNG", "png"),
    WEBP("WEBP", "webp")
}

private enum class CropAspect(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f),
    PORTRAIT("9:16", 9f / 16f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageEditorBottomSheet(
    sourceFile: File,
    onDismiss: () -> Unit,
    onSaved: (File) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var basePreview by remember(sourceFile.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var rotationDeg by remember { mutableIntStateOf(0) }
    var flipH by remember { mutableStateOf(false) }
    var flipV by remember { mutableStateOf(false) }
    var cropAspect by remember { mutableStateOf(CropAspect.ORIGINAL) }
    var outputFormat by remember {
        mutableStateOf(
            when (sourceFile.extension.lowercase()) {
                "png" -> ImageOutputFormat.PNG
                "webp" -> ImageOutputFormat.WEBP
                else -> ImageOutputFormat.JPEG
            }
        )
    }
    var quality by remember { mutableFloatStateOf(90f) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(sourceFile.absolutePath) {
        basePreview = withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 900) sample *= 2
            BitmapFactory.decodeFile(sourceFile.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    val transformedPreview by remember(basePreview, rotationDeg, flipH, flipV, cropAspect) {
        derivedStateOf {
            basePreview?.let { applyImageTransforms(it, rotationDeg, flipH, flipV, cropAspect.ratio) }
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
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Edit Image",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalAppFont.current,
                    color = colors.text
                )
                if (saving) ExpressiveCircularLoader(size = 20.dp, color = colors.accent)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = transformedPreview
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                } else {
                    ExpressiveCircularLoader(size = 28.dp, color = colors.accent)
                }
            }

            // Transform controls
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(modifier = Modifier.weight(1f), onClick = { rotationDeg = (rotationDeg + 270) % 360 }) {
                    Icon(Icons.Outlined.RotateLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                FilledTonalButton(modifier = Modifier.weight(1f), onClick = { rotationDeg = (rotationDeg + 90) % 360 }) {
                    Icon(Icons.Outlined.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                FilledTonalButton(modifier = Modifier.weight(1f), onClick = { flipH = !flipH }) {
                    Icon(Icons.Outlined.Flip, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                FilledTonalButton(modifier = Modifier.weight(1f), onClick = { flipV = !flipV }) {
                    Icon(Icons.Outlined.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            Text("Crop Aspect", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.muted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CropAspect.entries.forEach { aspect ->
                    val sel = cropAspect == aspect
                    Text(
                        text = aspect.label,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (sel) colors.accent else colors.text,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (sel) colors.accent.copy(alpha = 0.16f) else colors.card)
                            .border(1.dp, if (sel) colors.accent else colors.line, RoundedCornerShape(50))
                            .clickable { cropAspect = aspect }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Text("Format", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageOutputFormat.entries.forEach { fmt ->
                    val sel = outputFormat == fmt
                    Text(
                        text = fmt.label,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (sel) colors.accent else colors.text,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (sel) colors.accent.copy(alpha = 0.16f) else colors.card)
                            .border(1.dp, if (sel) colors.accent else colors.line, RoundedCornerShape(50))
                            .clickable { outputFormat = fmt }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            if (outputFormat != ImageOutputFormat.PNG) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Compression quality", fontSize = 12.sp, color = colors.muted)
                    Text("${quality.roundToInt()}%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                }
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 20f..100f)
            }

            Button(
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    saving = true
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            runCatching {
                                val full = BitmapFactory.decodeFile(sourceFile.absolutePath)
                                    ?: error("Failed to decode image")
                                val edited = applyImageTransforms(full, rotationDeg, flipH, flipV, cropAspect.ratio)
                                if (edited !== full) full.recycle()
                                val parent = sourceFile.parentFile ?: context.filesDir
                                val outName = "${sourceFile.nameWithoutExtension}_edited_${System.currentTimeMillis() % 10000}.${outputFormat.ext}"
                                val outFile = File(parent, outName)
                                val compressFmt = when (outputFormat) {
                                    ImageOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
                                    ImageOutputFormat.PNG -> Bitmap.CompressFormat.PNG
                                    ImageOutputFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        Bitmap.CompressFormat.WEBP_LOSSY
                                    } else {
                                        @Suppress("DEPRECATION")
                                        Bitmap.CompressFormat.WEBP
                                    }
                                }
                                FileOutputStream(outFile).use { out ->
                                    edited.compress(compressFmt, quality.roundToInt().coerceIn(20, 100), out)
                                }
                                edited.recycle()
                                outFile
                            }
                        }
                        saving = false
                        saved.onSuccess {
                            Toast.makeText(context, "Saved ${it.name}", Toast.LENGTH_LONG).show()
                            onSaved(it)
                            onDismiss()
                        }.onFailure {
                            Toast.makeText(context, it.localizedMessage ?: "Save failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            ) {
                Text("Save edited copy")
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

private fun applyImageTransforms(
    source: Bitmap,
    rotationDeg: Int,
    flipH: Boolean,
    flipV: Boolean,
    cropRatio: Float?
): Bitmap {
    val matrix = Matrix().apply {
        if (rotationDeg != 0) postRotate(rotationDeg.toFloat())
        if (flipH || flipV) postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
    }
    val transformed = if (matrix.isIdentity) source else {
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
    if (cropRatio == null || transformed.width <= 0 || transformed.height <= 0) return transformed
    val curRatio = transformed.width.toFloat() / transformed.height.toFloat()
    val (cropW, cropH) = if (curRatio > cropRatio) {
        (transformed.height * cropRatio).roundToInt().coerceIn(1, transformed.width) to transformed.height
    } else {
        transformed.width to (transformed.width / cropRatio).roundToInt().coerceIn(1, transformed.height)
    }
    val x = (transformed.width - cropW) / 2
    val y = (transformed.height - cropH) / 2
    val cropped = Bitmap.createBitmap(transformed, x, y, cropW, cropH)
    if (transformed !== source && transformed !== cropped) transformed.recycle()
    return cropped
}
