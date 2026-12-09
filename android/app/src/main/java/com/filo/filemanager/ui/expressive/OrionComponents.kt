package com.filo.filemanager.ui.expressive

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import com.filo.filemanager.ui.theme.LocalAppFont

/**
 * Pastel container + legible foreground pair for any semantic accent color,
 * matching Orion Store's `tonal(color)` system across Dusk/AMOLED/Light/Monochrome.
 */
@Composable
fun orionTonal(accent: Color): Pair<Color, Color> {
    val colors = ExpressiveTheme.colors
    if (ExpressiveTokens.isMonochrome) {
        return if (colors.isDark) {
            Color(0xFF1F1F1F) to Color(0xFFF0F0F0)
        } else {
            Color(0xFFE6E6E6) to Color(0xFF141414)
        }
    }
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(accent.toArgb(), it) }
    return if (colors.isDark) {
        Color.hsl(hsl[0], (hsl[1] * 0.72f).coerceAtMost(0.76f), 0.25f) to
            Color.hsl(hsl[0], hsl[1].coerceAtMost(0.84f), 0.84f)
    } else {
        Color.hsl(hsl[0], (hsl[1] * 0.70f).coerceAtMost(0.75f), 0.89f) to
            Color.hsl(hsl[0], hsl[1].coerceAtMost(0.84f), 0.30f)
    }
}

/**
 * Slowly rotating scalloped polygon watermark used in Orion hero cards, Bento tiles, and footers.
 */
@Composable
fun OrionSpinner(
    polygon: RoundedPolygon,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    periodMs: Int = 24_000
) {
    val reduced = LocalReducedMotion.current
    val angleState: State<Float>? = if (reduced) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "orion_spinner")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = periodMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "spinner_deg"
        )
    }

    Spacer(
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = angleState?.value ?: 0f }
            .drawWithCache {
                val bounds = polygon.calculateBounds()
                val bw = (bounds[2] - bounds[0]).coerceAtLeast(0.001f)
                val bh = (bounds[3] - bounds[1]).coerceAtLeast(0.001f)
                val androidPath = android.graphics.Path()
                polygon.toPath(androidPath)
                val matrix = android.graphics.Matrix().apply {
                    postTranslate(-bounds[0], -bounds[1])
                    postScale(this@drawWithCache.size.width / bw, this@drawWithCache.size.height / bh)
                }
                androidPath.transform(matrix)
                val composePath = androidPath.asComposePath()
                onDrawBehind {
                    drawPath(composePath, color = color)
                }
            }
    )
}

/**
 * 40dp (or custom) tonal icon container in circular or scalloped polygon shape.
 */
@Composable
fun OrionTonalIcon(
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    shape: Shape = CircleShape
) {
    val (bg, fg) = orionTonal(accent)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}

/**
 * Squash-on-press spring wrapper + clip + clickable matching Orion Store's `springClick`.
 */
@Composable
fun Modifier.orionSpringClick(
    shape: Shape = RoundedCornerShape(20.dp),
    pressedScale: Float = 0.95f,
    onClick: () -> Unit
): Modifier {
    val reduced = LocalReducedMotion.current
    val speed = LocalMotionSpeed.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = if (reduced) {
        null
    } else {
        animateFloatAsState(
            targetValue = if (pressed) pressedScale else 1f,
            animationSpec = if (speed == com.filo.filemanager.MotionSpeed.SNAPPY) {
                androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 750f)
            } else {
                ExpressiveMotion.SpringSpec
            },
            label = "orion_press"
        )
    }
    return this
        .graphicsLayer {
            val s = scaleState?.value ?: 1f
            scaleX = s
            scaleY = s
        }
        .clip(shape)
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(),
            onClick = onClick
        )
}

/**
 * Staggered rise-and-fade entrance for top-of-screen items (plays once per visible block).
 */
@Composable
fun Modifier.orionReveal(index: Int = 0): Modifier {
    if (index > 7 || LocalReducedMotion.current) return this
    val speed = LocalMotionSpeed.current
    var done by rememberSaveable { mutableStateOf(false) }
    if (done) return this
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (index > 0) {
            val stepMs = if (speed == com.filo.filemanager.MotionSpeed.SNAPPY) 8L else 16L
            kotlinx.coroutines.delay((index * stepMs).coerceAtMost(96L))
        }
        val spec = if (speed == com.filo.filemanager.MotionSpeed.SNAPPY) {
            androidx.compose.animation.core.spring<Float>(dampingRatio = 0.88f, stiffness = 780f)
        } else {
            androidx.compose.animation.core.spring<Float>(dampingRatio = 0.86f, stiffness = 560f)
        }
        p.animateTo(1f, spec)
        done = true
    }
    return graphicsLayer {
        val v = p.value.coerceIn(0f, 1f)
        alpha = v
        translationY = (1f - v) * 10.dp.toPx()
    }
}

/**
 * Orion Store Header Row:
 * - Left: 52dp full-pill search bar (`surfaceContainerHigh` / `insetCard`) with 40dp `Cookie9Sided` accent logo badge,
 *   live search input, clear button, and optional trailing action inside pill (e.g. Organise/Shield)
 * - Right: Settings icon button + Recycle Bin icon button (with optional trash badge count).
 */
@Composable
fun OrionSearchHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    onLeadingClick: (() -> Unit)? = null,
    onSettingsClick: () -> Unit,
    onMenuClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    trailingPillIcon: ImageVector? = null,
    trailingPillTint: Color? = null,
    onTrailingPillClick: (() -> Unit)? = null,
    settingsBadgeCount: Int = 0,
    onTrashClick: (() -> Unit)? = null,
    trashBadgeCount: Int = 0
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 52dp Search Pill
        Row(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .clip(CircleShape)
                .background(colors.card)
                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                .padding(start = 6.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Scalloped Cookie9Sided logo badge (clickable only when a navigation action is supplied)
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .then(
                        if (onLeadingClick != null) Modifier.orionSpringClick(OrionShapes.Cookie9Shape, onClick = onLeadingClick)
                        else Modifier.clip(OrionShapes.Cookie9Shape)
                    )
                    .background(colors.accent, OrionShapes.Cookie9Shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = "FILO",
                    tint = colors.ink,
                    modifier = Modifier.size(21.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = LocalAppFont.current,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    color = colors.text
                ),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = placeholder,
                                fontFamily = LocalAppFont.current,
                                fontSize = 15.sp,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )

            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = if (reduced) fadeIn() else fadeIn() + expandHorizontally(),
                exit = if (reduced) fadeOut() else fadeOut() + shrinkHorizontally()
            ) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = colors.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (query.isEmpty() && trailingPillIcon != null && onTrailingPillClick != null) {
                IconButton(
                    onClick = onTrailingPillClick,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = trailingPillIcon,
                        contentDescription = null,
                        tint = trailingPillTint ?: colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Settings gear + Recycle Bin to its right
        OrionSettingsAndTrashActions(
            onSettingsClick = onSettingsClick,
            onTrashClick = onTrashClick,
            trashBadgeCount = trashBadgeCount
        )
    }
}

/**
 * Recycle Bin icon button with optional count badge, placed at the top right of screens.
 */
@Composable
fun OrionTrashIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trashBadgeCount: Int = 0
) {
    val colors = ExpressiveTheme.colors
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Recycle Bin",
                tint = colors.text,
                modifier = Modifier.size(23.dp)
            )
        }
        if (trashBadgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-2).dp, y = 4.dp)
                    .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (trashBadgeCount > 99) "99+" else trashBadgeCount.toString(),
                    fontFamily = LocalAppFont.current,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.ink,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Consistent top-right Settings + Recycle Bin action pair (Recycle Bin to the right of Settings).
 */
@Composable
fun OrionSettingsAndTrashActions(
    onSettingsClick: (() -> Unit)? = null,
    onTrashClick: (() -> Unit)? = null,
    trashBadgeCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (onSettingsClick != null) {
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Settings",
                    tint = colors.text,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
        if (onTrashClick != null) {
            OrionTrashIconButton(
                onClick = onTrashClick,
                trashBadgeCount = trashBadgeCount
            )
        }
    }
}

/**
 * Orion Store horizontal filter toggle pill (`Choice`).
 * Tonal surface at rest (`20.dp` squircle), filled high-contrast light/primary pill (`14.dp`–`20.dp`) when checked.
 */
@Composable
fun OrionChoicePill(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.card,
        animationSpec = if (reduced) androidx.compose.animation.core.snap() else ExpressiveMotion.ColorTween,
        label = "choice_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.ink else colors.text,
        animationSpec = if (reduced) androidx.compose.animation.core.snap() else ExpressiveMotion.ColorTween,
        label = "choice_fg"
    )
    val corner by animateDpAsState(
        targetValue = if (selected) 14.dp else 20.dp,
        animationSpec = if (reduced) androidx.compose.animation.core.snap() else ExpressiveMotion.DpSpringSpec,
        label = "choice_corner"
    )
    val shape = RoundedCornerShape(corner)

    Row(
        modifier = modifier
            .height(40.dp)
            .orionSpringClick(shape, onClick = onClick)
            .background(bg, shape)
            .then(
                if (!selected) Modifier.border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
                else Modifier
            )
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = label,
            fontFamily = LocalAppFont.current,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Circular tonal action button in filter bars (Sort, Bin/Favorites, Refresh).
 */
@Composable
fun OrionFilterIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false
) {
    val colors = ExpressiveTheme.colors
    val bg = if (selected) colors.accent else colors.card
    val fg = if (selected) colors.ink else colors.text
    val shape = if (selected) RoundedCornerShape(14.dp) else CircleShape

    Box(
        modifier = modifier
            .size(40.dp)
            .orionSpringClick(shape, onClick = onClick)
            .background(bg, shape)
            .then(
                if (!selected) Modifier.border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Orion Section Header with title, optional subtitle, and circular `→` tonal arrow button.
 */
@Composable
fun OrionSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onMore: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 21.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (action != null) {
            action()
        }
        if (onMore != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .orionSpringClick(CircleShape, onClick = onMore)
                    .background(colors.card, CircleShape)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "See all $title",
                    tint = colors.text,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/**
 * Segmented list item corner geometry matching Orion's `GroupItem` / `SegmentedListItem`:
 * 20dp outer corners (top of first, bottom of last), 4dp inner corners, morphing fully round when selected.
 */
private val DefaultSegShapeBoth = RoundedCornerShape(22.dp)
private val DefaultSegShapeTop = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
private val DefaultSegShapeBottom = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
private val DefaultSegShapeMiddle = RoundedCornerShape(6.dp)

@Composable
fun orionSegmentedShape(
    index: Int,
    count: Int,
    selected: Boolean = false,
    outerRadius: Dp = 22.dp,
    innerRadius: Dp = 6.dp
): Shape {
    val isFirst = index == 0
    val isLast = index >= count - 1
    var animateCorners by remember { mutableStateOf(selected) }
    if (selected && !animateCorners) {
        animateCorners = true
    }

    if (!animateCorners && !selected) {
        if (outerRadius == 22.dp && innerRadius == 6.dp) {
            return when {
                isFirst && isLast -> DefaultSegShapeBoth
                isFirst -> DefaultSegShapeTop
                isLast -> DefaultSegShapeBottom
                else -> DefaultSegShapeMiddle
            }
        }
        return remember(isFirst, isLast, outerRadius, innerRadius) {
            val top = if (isFirst) outerRadius else innerRadius
            val bottom = if (isLast) outerRadius else innerRadius
            RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
        }
    }

    val reduced = LocalReducedMotion.current
    val targetTop = if (isFirst || selected) outerRadius else innerRadius
    val targetBottom = if (isLast || selected) outerRadius else innerRadius
    val top by animateDpAsState(
        targetValue = targetTop,
        animationSpec = if (reduced) androidx.compose.animation.core.snap() else ExpressiveMotion.DpSpringSpec,
        label = "seg_top"
    )
    val bottom by animateDpAsState(
        targetValue = targetBottom,
        animationSpec = if (reduced) androidx.compose.animation.core.snap() else ExpressiveMotion.DpSpringSpec,
        label = "seg_bottom"
    )
    return remember(top, bottom) {
        RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }
}

/**
 * Orion status deck / banner card (like `UpdateDeck` in Screenshot 1 & 4):
 * 28dp rounded container with leading cookie icon(s), bold title + muted subtitle, and right tonal pill CTA.
 */
@Composable
fun OrionBannerStrip(
    title: String,
    subtitle: String,
    buttonLabel: String,
    leadingContent: @Composable () -> Unit,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    onCardClick: (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onCardClick != null) Modifier.orionSpringClick(shape, onClick = onCardClick)
                else Modifier.clip(shape)
            )
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        leadingContent()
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
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = LocalAppFont.current,
                fontSize = 12.5.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .orionSpringClick(CircleShape, onClick = onAction)
                .background(colors.insetCard, CircleShape)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = buttonLabel,
                fontFamily = LocalAppFont.current,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Tonal informational card used inside Settings sub-pages, Cleaners, and Cloud screens.
 */
@Composable
fun OrionInfoCard(
    icon: ImageVector,
    title: String,
    body: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val (bg, fg) = orionTonal(accent)
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.orionSpringClick(shape, onClick = onClick)
                else Modifier.clip(shape)
            )
            .background(bg)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(OrionShapes.Cookie6Shape)
                .background(fg.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = body,
                fontFamily = LocalAppFont.current,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = fg.copy(alpha = 0.85f)
            )
        }
    }
}

/**
 * Orion Empty State: 96dp Cookie9Sided container + icon + crisp title + muted body + optional CTA.
 */
@Composable
fun OrionEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    accent: Color? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    val containerBg: Color
    val iconTint: Color
    if (accent != null) {
        val (bg, fg) = orionTonal(accent)
        containerBg = bg
        iconTint = fg
    } else {
        containerBg = colors.card
        iconTint = colors.muted
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .background(containerBg, OrionShapes.Cookie9Shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            fontFamily = LocalAppFont.current,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
            textAlign = TextAlign.Center
        )
        if (!body.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                fontFamily = LocalAppFont.current,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                color = colors.muted,
                textAlign = TextAlign.Center
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onAction,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.ink
                )
            ) {
                Text(
                    text = actionLabel,
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * Animated loading skeleton block.
 */
@Composable
fun OrionSkeleton(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    alphaProvider: (() -> Float)? = null
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val ownedAlpha: State<Float>? = if (alphaProvider != null || reduced) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "orion_skeleton")
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeleton_alpha"
        )
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = alphaProvider?.invoke() ?: ownedAlpha?.value ?: 0.7f
            }
            .clip(shape)
            .background(colors.card)
    )
}

@Composable
fun OrionListSkeleton(
    rows: Int = 6,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val sharedAlpha: State<Float>? = if (reduced) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "orion_list_skeleton")
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "list_skeleton_alpha"
        )
    }
    val alphaProvider: () -> Float = remember(sharedAlpha) {
        { sharedAlpha?.value ?: 0.7f }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        repeat(rows) { i ->
            val shape = when {
                rows <= 1 -> DefaultSegShapeBoth
                i == 0 -> DefaultSegShapeTop
                i >= rows - 1 -> DefaultSegShapeBottom
                else -> DefaultSegShapeMiddle
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.container)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrionSkeleton(Modifier.size(44.dp), shape = OrionShapes.Cookie9Shape, alphaProvider = alphaProvider)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrionSkeleton(Modifier.fillMaxWidth(0.55f).height(14.dp), shape = CircleShape, alphaProvider = alphaProvider)
                    OrionSkeleton(Modifier.fillMaxWidth(0.35f).height(11.dp), shape = CircleShape, alphaProvider = alphaProvider)
                }
            }
        }
    }
}

/**
 * Consistent Orion secondary screen top bar with circular back button, title/subtitle, and trailing actions.
 */
@Composable
fun OrionTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    onSubtitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .orionSpringClick(CircleShape, onClick = onBack)
                .background(colors.card, CircleShape)
                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = colors.text,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotEmpty()) {
                val subMod = if (onSubtitleClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onSubtitleClick)
                        .padding(vertical = 1.dp)
                } else Modifier
                Text(
                    text = subtitle,
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.5.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = subMod
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

/**
 * Orion-styled Bottom Sheet Header (44dp Cookie6Sided tonal badge + title + subtitle).
 */
@Composable
fun OrionSheetTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accent: Color? = null
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            val bg: Color
            val fg: Color
            if (accent != null) {
                val pair = orionTonal(accent)
                bg = pair.first
                fg = pair.second
            } else {
                bg = colors.card
                fg = colors.accent
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(bg, OrionShapes.Cookie6Shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
