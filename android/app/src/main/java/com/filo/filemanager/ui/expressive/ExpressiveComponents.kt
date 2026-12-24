package com.filo.filemanager.ui.expressive

import com.filo.filemanager.R
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.sync.withPermit
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.filo.filemanager.ui.theme.LocalAppFont
import com.filo.filemanager.FileItem

// ═══════════════════════════════════════════════════════════════════════
// SECTION TITLE + CONTAINER
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    color: Color = ExpressiveTheme.colors.text
) {
    Text(
        text = title,
        fontSize = 21.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = LocalAppFont.current,
        color = color,
        modifier = modifier
    )
}

val LocalCornerRoundness = staticCompositionLocalOf { 0.5f }
val LocalBackgroundStyle = staticCompositionLocalOf { com.filo.filemanager.BackgroundStyle.FILO_RINGS }
val LocalListDensity = staticCompositionLocalOf { com.filo.filemanager.ListDensity.DEFAULT }
val LocalShowNavLabels = staticCompositionLocalOf { true }
val LocalShowFileExtensions = staticCompositionLocalOf { true }

fun displayFileName(file: FileItem, showExtensions: Boolean): String {
    if (showExtensions || file.type == "folder") return file.name
    val dotIdx = file.name.lastIndexOf('.')
    return if (dotIdx > 0) file.name.substring(0, dotIdx) else file.name
}

@Composable
fun SectionContainer(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = (28f * (LocalCornerRoundness.current * 2).coerceIn(0f, 2f)).dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = ExpressiveTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .background(colors.container)
            .border(
                1.dp,
                colors.line.copy(alpha = colors.lineAlpha),
                RoundedCornerShape(cornerRadius)
            )
            .padding(14.dp),
        content = content
    )
}

@Composable
fun InnerCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = (22f * (LocalCornerRoundness.current * 2).coerceIn(0f, 2f)).dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val colors = ExpressiveTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .background(colors.card)
            .border(
                1.dp,
                colors.line.copy(alpha = colors.lineAlpha * 0.8f),
                RoundedCornerShape(cornerRadius)
            )
            .padding(contentPadding),
        content = content
    )
}

// ═══════════════════════════════════════════════════════════════════════
// HEADERS (Refined to Orion Store proportion & surface language)
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun ExpressiveScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    onSubtitleClick: (() -> Unit)? = null,
    subtitleChevron: Boolean = false,
    leftIcon: ImageVector = Icons.Default.Menu,
    onLeftClick: (() -> Unit)? = null,
    leftDescription: String? = null,
    rightIcon: ImageVector? = null,
    onRightClick: () -> Unit = {},
    rightDescription: String = "",
    rightAction: (@Composable () -> Unit)? = null,
    showSearch: Boolean = false,
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    searchPlaceholder: String = "Search files & folders...",
    onAiSearchClick: (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    val titleFontSize = when {
        rightAction != null -> when {
            title.length > 14 -> 18.sp
            title.length > 10 -> 20.sp
            else -> 22.sp
        }
        title.length > 16 -> 22.sp
        title.length > 12 -> 24.sp
        else -> 26.sp
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .then(
                        if (onLeftClick != null) Modifier.orionSpringClick(CircleShape, onClick = onLeftClick)
                        else Modifier.clip(CircleShape)
                    )
                    .background(colors.card, CircleShape)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = leftIcon,
                    contentDescription = leftDescription ?: stringResource(R.string.nav_open_menu),
                    tint = colors.text,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = title,
                    fontSize = titleFontSize,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalAppFont.current,
                    color = colors.text,
                    letterSpacing = (-0.3).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(1.dp))
                    if (onSubtitleClick != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onSubtitleClick)
                                .padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = subtitle,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Normal,
                                fontFamily = LocalAppFont.current,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subtitleChevron) {
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = stringResource(R.string.switch_storage),
                                    tint = colors.muted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = subtitle,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = LocalAppFont.current,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (rightAction != null) {
                rightAction()
            } else if (rightIcon != null) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .orionSpringClick(CircleShape, onClick = onRightClick)
                        .background(colors.card, CircleShape)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = rightIcon,
                        contentDescription = rightDescription,
                        tint = colors.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (showSearch) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))

                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.weight(1f),
                    textStyle = TextStyle(
                        fontSize = 15.sp,
                        color = colors.text,
                        fontWeight = FontWeight.Normal,
                        fontFamily = LocalAppFont.current
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    singleLine = true,
                    decorationBox = { innerTextField ->
                        if (query.isEmpty()) {
                            Text(
                                text = searchPlaceholder,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Normal,
                                fontFamily = LocalAppFont.current,
                                color = colors.muted.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                )

                if (onAiSearchClick != null) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .orionSpringClick(OrionShapes.Cookie9Shape, onClick = onAiSearchClick)
                            .background(colors.insetCard, OrionShapes.Cookie9Shape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = stringResource(R.string.ai_search_organise),
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExpressiveHeader(
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    leftAction: (@Composable () -> Unit)? = null,
    rightAction: (@Composable () -> Unit)? = null
) {
    ExpressiveScreenHeader(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        leftIcon = Icons.Default.Menu,
        rightAction = rightAction,
        rightIcon = null,
        showSearch = false
    )
}

@Composable
fun PageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    OrionTopBar(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        modifier = modifier,
        actions = actions ?: {}
    )
}

// ═══════════════════════════════════════════════════════════════════════
// EXPRESSIVE SWITCH
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 0.dp,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "switch_knob"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.accent else colors.insetCard,
        animationSpec = if (reduced) snap() else tween(180),
        label = "switch_track"
    )
    val knobColor = if (checked) colors.ink else colors.muted

    Box(
        modifier = modifier
            .width(58.dp)
            .height(34.dp)
            .clip(CircleShape)
            .background(trackColor.copy(alpha = if (enabled) 1f else 0.45f))
            .then(
                if (!checked) Modifier.border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 1.6f), CircleShape)
                else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .offset(x = thumbOffset)
                .clip(CircleShape)
                .background(knobColor)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// EXPRESSIVE SLIDER
// ═══════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true
) {
    val colors = ExpressiveTheme.colors
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        modifier = modifier.height(38.dp),
        colors = SliderDefaults.colors(
            thumbColor = colors.accent,
            activeTrackColor = colors.accent,
            inactiveTrackColor = colors.insetCard
        ),
        track = { sliderState ->
            SliderDefaults.Track(
                sliderState = sliderState,
                thumbTrackGapSize = 0.dp,
                trackInsideCornerSize = 0.dp,
                drawStopIndicator = null,
                colors = SliderDefaults.colors(
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.insetCard
                )
            )
        }
    )
}

// ═══════════════════════════════════════════════════════════════════════
// EXPRESSIVE CHIP (Aligned with OrionChoicePill)
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun ExpressiveChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconSize: Dp = 18.dp,
    iconSpacing: Dp = 7.dp,
    enabled: Boolean = true
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled && selected -> colors.accent.copy(alpha = 0.42f)
            !enabled -> colors.card.copy(alpha = 0.55f)
            selected -> colors.accent
            else -> colors.card
        },
        animationSpec = if (reduced) snap() else ExpressiveMotion.ColorTween,
        label = "chip_bg"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            !enabled && selected -> colors.ink.copy(alpha = 0.72f)
            !enabled -> colors.muted.copy(alpha = 0.48f)
            selected -> colors.ink
            else -> colors.text
        },
        animationSpec = if (reduced) snap() else ExpressiveMotion.ColorTween,
        label = "chip_fg"
    )
    val corner by animateDpAsState(
        targetValue = if (selected) 14.dp else 20.dp,
        animationSpec = if (reduced) snap() else ExpressiveMotion.DpSpringSpec,
        label = "chip_corner"
    )
    val shape = RoundedCornerShape(corner)
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .height(40.dp)
            .then(
                if (enabled) Modifier.pressScale(pressedScale = 0.95f, interactionSource = interactionSource)
                else Modifier
            )
            .clip(shape)
            .background(bgColor)
            .then(
                if (!selected || !enabled) Modifier.border(1.dp, colors.line.copy(alpha = colors.lineAlpha * if (enabled) 1f else 0.55f), shape)
                else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(iconSize)
            )
            Spacer(modifier = Modifier.width(iconSpacing))
        }
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontFamily = LocalAppFont.current,
            color = textColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// BOTTOM SHEET CONTENT
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun ExpressiveSheetContent(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = ExpressiveTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.container)
            .navigationBarsPadding()
            .padding(bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .padding(top = 12.dp, bottom = 8.dp)
                .width(38.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.muted.copy(alpha = 0.38f))
        )
        if (icon != null || !subtitle.isNullOrEmpty()) {
            OrionSheetTitle(
                title = title,
                subtitle = subtitle,
                icon = icon,
                accent = accent
            )
        } else {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = LocalAppFont.current,
                color = colors.text,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        content()
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.size - 1)
    return String.format(java.util.Locale.US, "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}

private val folderMetaCache = android.util.LruCache<String, String>(2048)
private val folderMetaPermits = kotlinx.coroutines.sync.Semaphore(3)

data class FolderMetaLabels(
    val empty: String,
    val oneItem: String,
    val nItemsTemplate: String,
    val folder: String
) {
    fun nItems(n: Int): String = String.format(java.util.Locale.getDefault(), nItemsTemplate, n)
}

private fun quickFolderMeta(file: FileItem, labels: FolderMetaLabels): String {
    if (file.size.contains("file") || file.size.contains("item")) return file.size
    val count = file.folderItemCount
    return if (count != null) {
        if (count == 1) labels.oneItem else labels.nItems(count)
    } else if (file.size.isNotEmpty() && !file.size.equals("folder", true)) {
        file.size
    } else labels.folder
}

@Composable
fun rememberFolderMeta(file: FileItem): String {
    val context = LocalContext.current
    val labels = remember(context) {
        FolderMetaLabels(
            empty = context.getString(R.string.meta_folder_empty),
            oneItem = context.getString(R.string.meta_folder_one_item),
            // resolve the plural template once; %1$d is filled in later on the IO thread
            nItemsTemplate = context.getString(R.string.meta_folder_n_items, 0).replaceFirst("0", "%1\$d"),
            folder = context.getString(R.string.meta_folder_label)
        )
    }
    val key = remember(file.path, file.lastModified, file.sizeBytes, file.folderItemCount, file.size, labels) {
        "${file.path}|${file.lastModified}|${file.sizeBytes}|${file.folderItemCount}|${file.size}|$labels"
    }
    val cached = folderMetaCache.get(key)
    if (cached != null) return cached
    if (file.folderItemCount != null || file.size.contains("file") || file.size.contains("item")) {
        return remember(key) {
            formatFolderMeta(file, labels).also { folderMetaCache.put(key, it) }
        }
    }
    val state = produceState(
        initialValue = quickFolderMeta(file, labels),
        key
    ) {
        kotlinx.coroutines.delay(50L)
        val computed = folderMetaPermits.withPermit {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                formatFolderMeta(file, labels)
            }
        }
        folderMetaCache.put(key, computed)
        value = computed
    }
    return state.value
}

fun formatFolderMeta(file: FileItem, labels: FolderMetaLabels): String {
    if (file.size.contains("file") || file.size.contains("item")) return file.size
    val count = file.folderItemCount ?: try {
        val path = java.nio.file.Paths.get(file.path)
        if (java.nio.file.Files.isDirectory(path)) {
            var directCount = 0
            java.nio.file.Files.newDirectoryStream(path).use { stream ->
                for (entry in stream) {
                    val name = entry.fileName?.toString()
                    if (name != null && !name.startsWith(".")) {
                        directCount++
                    }
                }
            }
            directCount
        } else null
    } catch (_: Exception) {
        try {
            val f = java.io.File(file.path)
            if (f.exists() && f.isDirectory) f.list()?.count { !it.startsWith(".") } ?: 0 else null
        } catch (_: Exception) { null }
    }

    val countStr = if (count != null) {
        when (count) {
            0 -> labels.empty
            1 -> labels.oneItem
            else -> labels.nItems(count)
        }
    } else if (file.size.isNotEmpty() && !file.size.equals("folder", true)) file.size else labels.folder

    return if (file.sizeBytes > 0L) {
        "$countStr · ${formatFileSize(file.sizeBytes)}"
    } else {
        countStr
    }
}

private val cachedDateFormatter = object : ThreadLocal<java.text.SimpleDateFormat>() {
    override fun initialValue(): java.text.SimpleDateFormat {
        return java.text.SimpleDateFormat("MMM d, yyyy · hh:mm a", java.util.Locale.getDefault())
    }
}
private val formattedMinuteDateCache = android.util.LruCache<Long, String>(1024)

fun formatFileDateTime(file: FileItem): String {
    val ts = file.lastModified
    if (ts > 0) {
        val minuteBucket = ts / 60_000L
        formattedMinuteDateCache.get(minuteBucket)?.let { return it }
        val formatted = cachedDateFormatter.get()?.format(java.util.Date(ts)) ?: return file.changed
        formattedMinuteDateCache.put(minuteBucket, formatted)
        return formatted
    }
    return file.changed
}

fun formatFileMeta(file: FileItem): String {
    val dateTime = formatFileDateTime(file)
    val rawSize = file.size
    val sizeStr = if (rawSize.isNotEmpty() && !rawSize.contains("file") && !rawSize.contains("item")) rawSize else formatFileSize(file.sizeBytes)
    return if (sizeStr.isNotEmpty() && dateTime.isNotEmpty()) {
        "$sizeStr · $dateTime"
    } else {
        sizeStr.ifEmpty { dateTime }
    }
}
