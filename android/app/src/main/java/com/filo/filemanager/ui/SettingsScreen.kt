package com.filo.filemanager.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lens
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.BackgroundStyle
import com.filo.filemanager.CardSurfaceStyle
import com.filo.filemanager.DarkSurfaceStyle
import com.filo.filemanager.IconShapeType
import com.filo.filemanager.LightSurfaceStyle
import com.filo.filemanager.ListDensity
import com.filo.filemanager.R
import com.filo.filemanager.ThemeMode
import com.filo.filemanager.data.AppLanguages
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import com.filo.filemanager.ui.theme.hsl
import kotlin.math.abs
import kotlin.math.round

private enum class SettingsPage(
    @androidx.annotation.StringRes val titleRes: Int,
    @androidx.annotation.StringRes val subtitleRes: Int,
    val icon: ImageVector,
    val accent: Color,
    val polygon: RoundedPolygon
) {
    APPEARANCE(
        titleRes = R.string.set_page_look_feel,
        subtitleRes = R.string.set_page_look_feel_sub,
        icon = Icons.Outlined.Palette,
        accent = ExpressiveTokens.OrionPurple,
        polygon = OrionShapes.Sunny
    ),
    SECURITY(
        titleRes = R.string.set_page_security,
        subtitleRes = R.string.set_page_security_sub,
        icon = Icons.Outlined.Security,
        accent = ExpressiveTokens.OrionIndigo,
        polygon = OrionShapes.Cookie9Sided
    ),
    ORGANISER(
        titleRes = R.string.set_page_organiser,
        subtitleRes = R.string.set_page_organiser_sub,
        icon = Icons.Outlined.FolderSpecial,
        accent = ExpressiveTokens.OrionGreen,
        polygon = OrionShapes.Clover4Leaf
    ),
    NEARBY(
        titleRes = R.string.set_page_send_receive,
        subtitleRes = R.string.set_page_send_receive_sub,
        icon = Icons.Outlined.Share,
        accent = ExpressiveTokens.OrionTeal,
        polygon = OrionShapes.Cookie6Sided
    ),
    VIEWERS_MUSIC(
        titleRes = R.string.set_page_viewers,
        subtitleRes = R.string.set_page_viewers_sub,
        icon = Icons.Outlined.Visibility,
        accent = ExpressiveTokens.OrionAmber,
        polygon = OrionShapes.Flower
    ),
    LANGUAGE_HAPTICS(
        titleRes = R.string.set_page_language,
        subtitleRes = R.string.set_page_language_sub,
        icon = Icons.Outlined.Translate,
        accent = ExpressiveTokens.OrionRose,
        polygon = OrionShapes.Pentagon
    ),
    ABOUT(
        titleRes = R.string.set_page_about,
        subtitleRes = R.string.set_page_about_sub,
        icon = Icons.Outlined.Info,
        accent = ExpressiveTokens.OrionTeal,
        polygon = OrionShapes.Cookie12Sided
    )
}

@Composable
fun SettingsScreen(
    state: AppState,
    onAction: (AppAction) -> Unit
) {
    var activeSubPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val haptics = com.filo.filemanager.haptics.rememberHapticsController { state.haptics }

    val hapticOnAction: (AppAction) -> Unit = remember(onAction, haptics) {
        { action ->
            if (action !is AppAction.SetShowSettingsScreen) {
                haptics.settingsToggle()
            }
            onAction(action)
        }
    }

    val currentPickingCategory = remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && currentPickingCategory.value != null) {
            val path = uri.path
            if (path != null && path.startsWith("/tree/primary:")) {
                val relPath = path.removePrefix("/tree/primary:")
                val absolutePath = "/storage/emulated/0/$relPath"
                hapticOnAction(AppAction.SetOrganiserPath(currentPickingCategory.value!!, absolutePath))
            } else if (path != null && path == "/tree/primary") {
                val absolutePath = "/storage/emulated/0"
                hapticOnAction(AppAction.SetOrganiserPath(currentPickingCategory.value!!, absolutePath))
            } else {
                hapticOnAction(AppAction.ShowToast(context.getString(R.string.select_internal_storage_error)))
            }
        }
        currentPickingCategory.value = null
    }

    val nearbyFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val path = uri.path
            val absolutePath = if (path != null && path.startsWith("/tree/primary:")) {
                val relPath = path.removePrefix("/tree/primary:")
                "/storage/emulated/0/$relPath"
            } else if (path != null && path == "/tree/primary") {
                "/storage/emulated/0"
            } else {
                null
            }
            if (absolutePath != null) {
                hapticOnAction(AppAction.NearbyShareAction.SetReceivePath(absolutePath))
                hapticOnAction(AppAction.ShowToast(context.getString(R.string.msg_received_folder_updated)))
            } else {
                hapticOnAction(AppAction.ShowToast(context.getString(R.string.select_internal_storage_error)))
            }
        }
    }

    BackHandler(enabled = activeSubPage != null) {
        activeSubPage = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
    ) {
        AnimatedContent(
            targetState = activeSubPage,
            transitionSpec = {
                if (reduced) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else if (targetState != null) {
                    (slideInHorizontally(ExpressiveMotion.IntOffsetFastTween) { it / 6 } + fadeIn(ExpressiveMotion.FastTween))
                        .togetherWith(slideOutHorizontally(ExpressiveMotion.IntOffsetExitTween) { -it / 6 } + fadeOut(ExpressiveMotion.FadeTween))
                } else {
                    (slideInHorizontally(ExpressiveMotion.IntOffsetFastTween) { -it / 6 } + fadeIn(ExpressiveMotion.FastTween))
                        .togetherWith(slideOutHorizontally(ExpressiveMotion.IntOffsetExitTween) { it / 6 } + fadeOut(ExpressiveMotion.FadeTween))
                }
            },
            label = "settings_nav"
        ) { page ->
            if (page == null) {
                SettingsHubContent(
                    state = state,
                    onAction = hapticOnAction,
                    onBack = { onAction(AppAction.SetShowSettingsScreen(false)) },
                    onOpenPage = { activeSubPage = it }
                )
            } else {
                SettingsSubPageScaffold(
                    page = page,
                    trashCount = state.trashFiles.size,
                    onBack = { activeSubPage = null },
                    onOpenTrash = { onAction(AppAction.SetTrashScreenVisible(true)) }
                ) {
                    when (page) {
                        SettingsPage.APPEARANCE -> SettingsThemeContent(state, hapticOnAction)
                        SettingsPage.SECURITY -> SettingsSecurityContent(state, hapticOnAction)
                        SettingsPage.ORGANISER -> SettingsOrganiserContent(state, launcher, currentPickingCategory)
                        SettingsPage.NEARBY -> SettingsNearbyShareContent(state, hapticOnAction, nearbyFolderLauncher)
                        SettingsPage.VIEWERS_MUSIC -> {
                            SettingsViewersContent(state, hapticOnAction)
                            Spacer(modifier = Modifier.height(16.dp))
                            SettingsMusicPlayerContent(state, hapticOnAction)
                        }
                        SettingsPage.LANGUAGE_HAPTICS -> {
                            SettingsHapticsCard(state, hapticOnAction)
                            Spacer(modifier = Modifier.height(14.dp))
                            SettingsLanguageContent(
                                currentLanguage = state.currentLanguage,
                                onSelectLanguage = { tag -> onAction(AppAction.SetLanguage(tag)) },
                                onHaptic = { haptics.settingsToggle() }
                            )
                        }
                        SettingsPage.ABOUT -> SettingsAboutContent(onAction = hapticOnAction)
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// ORION SETTINGS HUB (Quick Toggles + Storage Hero + Colorful Bento Grid)
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsHubContent(
    state: AppState,
    onAction: (AppAction) -> Unit,
    onBack: () -> Unit,
    onOpenPage: (SettingsPage) -> Unit
) {
    val context = LocalContext.current
    val colors = ExpressiveTheme.colors
    val isDarkActive = when (state.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 120.dp)
    ) {
        // Orion Settings Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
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
                    contentDescription = stringResource(R.string.common_back),
                    tint = colors.text,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_title),
                    fontFamily = LocalAppFont.current,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    letterSpacing = (-0.4).sp
                )
                Text(
                    text = stringResource(R.string.post_settings_free, "%.1f".format(state.storageFreeGb)),
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .orionSpringClick(OrionShapes.Cookie9Shape, onClick = { onOpenPage(SettingsPage.APPEARANCE) })
                        .background(colors.card, OrionShapes.Cookie9Shape)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), OrionShapes.Cookie9Shape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Palette,
                        contentDescription = stringResource(R.string.set_theme),
                        tint = colors.accent,
                        modifier = Modifier.size(19.dp)
                    )
                }
                OrionTrashIconButton(
                    onClick = { onAction(AppAction.SetTrashScreenVisible(true)) },
                    trashBadgeCount = state.trashFiles.size
                )
            }
        }

        // Quick Toggles Label
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.set_quick_toggles),
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text
            )
            Text(
                text = stringResource(R.string.set_tap_to_switch),
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted
            )
        }

        // 2-Column 76dp Morphing Quick Toggle Tiles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val themeLabel = when {
                state.isMonochrome -> if (isDarkActive) stringResource(R.string.post_mono_dark) else stringResource(R.string.post_mono_light)
                state.themeMode == ThemeMode.SYSTEM -> if (isDarkActive) stringResource(R.string.post_system_dark) else stringResource(R.string.post_system_light)
                state.themeMode == ThemeMode.LIGHT -> if (state.lightSurfaceStyle == LightSurfaceStyle.CRISP) stringResource(R.string.post_light_crisp) else stringResource(R.string.post_light_warm)
                state.darkSurfaceStyle == DarkSurfaceStyle.AMOLED -> stringResource(R.string.post_dark_amoled)
                else -> stringResource(R.string.post_dark_dusk)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickToggleTile(
                    icon = if (isDarkActive) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                    title = stringResource(R.string.set_theme),
                    value = themeLabel,
                    checked = isDarkActive,
                    onClick = {
                        val next = when (state.themeMode) {
                            ThemeMode.SYSTEM -> ThemeMode.DARK
                            ThemeMode.DARK -> ThemeMode.LIGHT
                            ThemeMode.LIGHT -> ThemeMode.SYSTEM
                        }
                        onAction(AppAction.SetThemeMode(next))
                    },
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    icon = Icons.Outlined.Contrast,
                    title = if (isDarkActive) stringResource(R.string.set_amoled) else stringResource(R.string.post_light_surface),
                    value = when {
                        state.isMonochrome -> stringResource(R.string.post_locked_mono)
                        isDarkActive -> if (state.darkSurfaceStyle == DarkSurfaceStyle.AMOLED) stringResource(R.string.set_pure_black) else stringResource(R.string.set_dusk)
                        else -> if (state.lightSurfaceStyle == LightSurfaceStyle.CRISP) stringResource(R.string.post_crisp_white) else stringResource(R.string.post_warm_paper)
                    },
                    checked = if (isDarkActive) {
                        state.darkSurfaceStyle == DarkSurfaceStyle.AMOLED && !state.isMonochrome
                    } else {
                        state.lightSurfaceStyle == LightSurfaceStyle.CRISP && !state.isMonochrome
                    },
                    enabled = !state.isMonochrome,
                    onDisabledClick = {
                        onAction(AppAction.ShowToast(context.getString(R.string.post_monochrome_disabled)))
                    },
                    onClick = {
                        if (isDarkActive) {
                            val next = if (state.darkSurfaceStyle == DarkSurfaceStyle.AMOLED) DarkSurfaceStyle.STANDARD else DarkSurfaceStyle.AMOLED
                            onAction(AppAction.SetDarkSurfaceStyle(next))
                        } else {
                            val next = if (state.lightSurfaceStyle == LightSurfaceStyle.CRISP) LightSurfaceStyle.WARM else LightSurfaceStyle.CRISP
                            onAction(AppAction.SetLightSurfaceStyle(next))
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickToggleTile(
                    icon = Icons.Outlined.Wallpaper,
                    title = stringResource(R.string.set_material_you),
                    value = if (state.useDynamicSystemTheme) stringResource(R.string.set_on) else stringResource(R.string.set_off),
                    checked = state.useDynamicSystemTheme,
                    onClick = { onAction(AppAction.SetDynamicSystemTheme(!state.useDynamicSystemTheme)) },
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    icon = Icons.Outlined.Visibility,
                    title = stringResource(R.string.set_hidden_files),
                    value = if (state.showHiddenFiles) stringResource(R.string.set_shown) else stringResource(R.string.set_hidden),
                    checked = state.showHiddenFiles,
                    onClick = { onAction(AppAction.SetShowHiddenFiles(!state.showHiddenFiles)) },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickToggleTile(
                    icon = Icons.Outlined.Vibration,
                    title = stringResource(R.string.set_haptics),
                    value = if (state.haptics.masterEnabled) stringResource(R.string.set_on) else stringResource(R.string.set_off),
                    checked = state.haptics.masterEnabled,
                    onClick = { onAction(AppAction.ToggleHapticsMaster(!state.haptics.masterEnabled)) },
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    icon = if (state.isListMode) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                    title = stringResource(R.string.set_layout),
                    value = if (state.isListMode) stringResource(R.string.set_view_list) else stringResource(R.string.set_grid_n_col, state.gridColumns),
                    checked = !state.isListMode,
                    onClick = { onAction(AppAction.ToggleViewMode) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Everything else Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Text(
                text = stringResource(R.string.set_everything_else),
                fontFamily = LocalAppFont.current,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text
            )
            Text(
                text = stringResource(R.string.set_everything_else_sub),
                fontFamily = LocalAppFont.current,
                fontSize = 12.5.sp,
                color = colors.muted
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Full-width Hero Bento Card: Storage & Cleaner
        StorageCleanerHeroBentoCard(
            freeGb = state.storageFreeGb,
            totalGb = state.storageTotalGb,
            onOpenCleaner = { onAction(AppAction.SetCleanerScreenVisible(true)) },
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // 2-Column Colorful Bento Grid
        val bentoRows = listOf(
            SettingsPage.APPEARANCE to SettingsPage.NEARBY,
            SettingsPage.SECURITY to SettingsPage.ORGANISER,
            SettingsPage.VIEWERS_MUSIC to SettingsPage.LANGUAGE_HAPTICS
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            bentoRows.forEach { (left, right) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoSettingsCard(
                        page = left,
                        onClick = { onOpenPage(left) },
                        modifier = Modifier.weight(1f)
                    )
                    BentoSettingsCard(
                        page = right,
                        onClick = { onOpenPage(right) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        VaultHeroBentoCard(
            onOpenVault = { onAction(AppAction.RequestOpenVault) },
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        AboutHeroBentoCard(
            onOpenAbout = { onOpenPage(SettingsPage.ABOUT) },
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun QuickToggleTile(
    icon: ImageVector,
    title: String,
    value: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDisabledClick: (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = if (checked && enabled) colors.accent else colors.container,
        animationSpec = if (reduced) snap() else ExpressiveMotion.ColorTween,
        label = "qt_bg"
    )
    val fg by animateColorAsState(
        targetValue = when {
            !enabled -> colors.muted.copy(alpha = 0.45f)
            checked -> colors.ink
            else -> colors.text
        },
        animationSpec = if (reduced) snap() else ExpressiveMotion.ColorTween,
        label = "qt_fg"
    )
    val subColor = when {
        !enabled -> colors.muted.copy(alpha = 0.4f)
        checked -> colors.ink.copy(alpha = 0.75f)
        else -> colors.muted
    }
    val corner by animateDpAsState(
        targetValue = if (checked && enabled) 38.dp else 18.dp,
        animationSpec = if (reduced) snap() else ExpressiveMotion.DpSpringSpec,
        label = "qt_corner"
    )
    val shape = RoundedCornerShape(corner)

    Row(
        modifier = modifier
            .height(74.dp)
            .clip(shape)
            .background(bg)
            .then(
                if (!checked || !enabled) Modifier.border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
                else Modifier
            )
            .clickable(enabled = enabled || onDisabledClick != null) {
                if (enabled) onClick() else onDisabledClick?.invoke()
            }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(21.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StorageCleanerHeroBentoCard(
    freeGb: Float,
    totalGb: Float,
    onOpenCleaner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = orionTonal(ExpressiveTokens.OrionBlue)
    val shape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(156.dp)
            .orionSpringClick(shape, onClick = onOpenCleaner)
            .background(bg, shape)
            .padding(18.dp)
    ) {
        OrionSpinner(
            polygon = OrionShapes.Cookie12Sided,
            color = fg.copy(alpha = 0.08f),
            size = 136.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 24.dp, y = 26.dp)
        )

        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(fg.copy(alpha = 0.14f), OrionShapes.Cookie9Shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CleaningServices,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(21.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = stringResource(R.string.set_storage_cleaner),
                fontFamily = LocalAppFont.current,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.set_storage_cleaner_sub, "%.1f".format(freeGb), "%.0f".format(totalGb)),
                fontFamily = LocalAppFont.current,
                fontSize = 12.5.sp,
                color = fg.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BentoSettingsCard(
    page: SettingsPage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = orionTonal(page.accent)
    val shape = RoundedCornerShape(26.dp)
    val badgeShape = remember(page) { OrionShapes.shapeOf(page.polygon) }

    Box(
        modifier = modifier
            .height(152.dp)
            .orionSpringClick(shape, onClick = onClick)
            .background(bg, shape)
            .padding(16.dp)
    ) {
        OrionSpinner(
            polygon = page.polygon,
            color = fg.copy(alpha = 0.08f),
            size = 112.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 24.dp, y = 26.dp)
        )

        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(fg.copy(alpha = 0.14f), badgeShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = page.icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = stringResource(page.titleRes),
                fontFamily = LocalAppFont.current,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(page.subtitleRes),
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                color = fg.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VaultHeroBentoCard(
    onOpenVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = orionTonal(ExpressiveTokens.OrionIndigo)
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
            .orionSpringClick(shape, onClick = onOpenVault)
            .background(bg, shape)
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        OrionSpinner(
            polygon = OrionShapes.Cookie9Sided,
            color = fg.copy(alpha = 0.08f),
            size = 96.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 20.dp, y = 22.dp)
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(fg.copy(alpha = 0.14f), OrionShapes.Cookie9Shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.EnhancedEncryption,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.set_vault),
                    fontFamily = LocalAppFont.current,
                    fontSize = 17.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.set_vault_sub),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = fg.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = stringResource(R.string.set_unlock_vault),
                tint = fg.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun AboutHeroBentoCard(
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = orionTonal(ExpressiveTokens.OrionTeal)
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
            .orionSpringClick(shape, onClick = onOpenAbout)
            .background(bg, shape)
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        OrionSpinner(
            polygon = OrionShapes.Cookie12Sided,
            color = fg.copy(alpha = 0.08f),
            size = 96.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 20.dp, y = 22.dp)
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(fg.copy(alpha = 0.14f), OrionShapes.Cookie12Shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.set_page_about),
                        fontFamily = LocalAppFont.current,
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.set_about_developer),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = fg.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(R.string.set_open_about),
                tint = fg.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// TINTED SUB-PAGE SCAFFOLD
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsSubPageScaffold(
    page: SettingsPage,
    trashCount: Int,
    onBack: () -> Unit,
    onOpenTrash: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val (heroBg, heroFg) = orionTonal(page.accent)
    val badgeShape = remember(page) { OrionShapes.shapeOf(page.polygon) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        OrionTopBar(
            title = stringResource(page.titleRes),
            onBack = onBack,
            actions = {
                OrionTrashIconButton(
                    onClick = onOpenTrash,
                    trashBadgeCount = trashCount
                )
            }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(heroBg)
                    .padding(18.dp)
            ) {
                OrionSpinner(
                    polygon = page.polygon,
                    color = heroFg.copy(alpha = 0.08f),
                    size = 110.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 20.dp, y = 24.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(heroFg.copy(alpha = 0.15f), badgeShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(page.icon, contentDescription = null, tint = heroFg, modifier = Modifier.size(22.dp))
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(page.titleRes),
                            fontFamily = LocalAppFont.current,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = heroFg
                        )
                        Text(
                            text = stringResource(page.subtitleRes),
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.5.sp,
                            color = heroFg.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            content()

            Spacer(modifier = Modifier.height(120.dp))
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// SUB-PAGE 1: APPEARANCE (100% Preserved Controls)
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsThemeContent(state: AppState, onAction: (AppAction) -> Unit) {
    val context = LocalContext.current
    val colors = ExpressiveTheme.colors
    val isDarkThemeActive = when (state.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    // Live Look & Feel Preview Card
    val previewRadius = (24f * (state.cornerRoundness * 2f).coerceIn(0.25f, 1.8f)).dp
    val previewShape = RoundedCornerShape(previewRadius)
    val activePreviewShape = IconShapes.forType(state.activeIconShape)
    val previewBold = state.textDecorations.contains("Bold")
    val previewItalic = state.textDecorations.contains("Italics")
    val previewUnderline = state.textDecorations.contains("Underline")
    val previewStrike = state.textDecorations.contains("Strikethrough")
    val previewDecoration = when {
        previewUnderline && previewStrike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
        previewUnderline -> TextDecoration.Underline
        previewStrike -> TextDecoration.LineThrough
        else -> TextDecoration.None
    }
    val previewPadV = when (state.listDensity) {
        ListDensity.COMPACT -> 7.dp
        ListDensity.DEFAULT -> 10.dp
        ListDensity.COZY -> 14.dp
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(previewShape)
            .background(colors.container)
            .then(
                if (colors.lineAlpha > 0f) {
                    Modifier.border(
                        width = if (state.cardSurfaceStyle == CardSurfaceStyle.ELEVATED) 1.5.dp else 1.dp,
                        color = colors.line.copy(alpha = colors.lineAlpha),
                        shape = previewShape
                    )
                } else Modifier
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.post_preview),
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.accent
            )
            Box(
                modifier = Modifier
                    .background(colors.accent.copy(alpha = 0.16f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "FILO",
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent
                )
            }
        }

        // Mock Folder & File Row reflecting Icon Shape, Density, Text Scale, Font, Decorations, Extensions
        listOf(
            Triple("Design_Projects", "12 items · Folder", true),
            Triple(if (state.showFileExtensions) "Launch_Notes.pdf" else "Launch_Notes", "2.4 MB · Today", false)
        ).forEachIndexed { idx, (name, meta, isFolder) ->
            val rowShape = orionSegmentedShape(idx, 2, outerRadius = (18f * (state.cornerRoundness * 2f).coerceIn(0.3f, 1.5f)).dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(colors.card)
                    .then(
                        if (colors.lineAlpha > 0f) {
                            Modifier.border(0.75.dp, colors.line.copy(alpha = colors.lineAlpha * 0.7f), rowShape)
                        } else Modifier
                    )
                    .padding(horizontal = 12.dp, vertical = previewPadV),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(
                            when (state.listDensity) {
                                ListDensity.COMPACT -> 34.dp
                                ListDensity.DEFAULT -> 40.dp
                                ListDensity.COZY -> 46.dp
                            }
                        )
                        .clip(activePreviewShape)
                        .background(if (isFolder) colors.accent else colors.accent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFolder) Icons.Outlined.Folder else Icons.Outlined.Description,
                        contentDescription = null,
                        tint = if (isFolder) colors.ink else colors.accent,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        fontFamily = LocalAppFont.current,
                        fontSize = (14.5f * state.mainTextScale).sp,
                        fontWeight = if (previewBold) FontWeight.Bold else FontWeight.Medium,
                        fontStyle = if (previewItalic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = previewDecoration,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = meta,
                        fontFamily = LocalAppFont.current,
                        fontSize = (11.5f * state.subTextScale).sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // Group 1: Appearance Mode
    LookAndFeelSectionHeader(
        title = stringResource(R.string.post_theme_mode),
        subtitle = when (state.themeMode) {
            ThemeMode.SYSTEM -> "Following device setting · ${if (isDarkThemeActive) "Dark Mode" else "Light Mode"} active"
            ThemeMode.DARK -> "Dark Mode is active"
            ThemeMode.LIGHT -> "Light Mode is active"
        }
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.container)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.theme_mode_label),
            fontFamily = LocalAppFont.current,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.text
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple(ThemeMode.SYSTEM, stringResource(R.string.theme_system), Icons.Outlined.BrightnessAuto),
                Triple(ThemeMode.LIGHT, stringResource(R.string.theme_light), Icons.Outlined.LightMode),
                Triple(ThemeMode.DARK, stringResource(R.string.theme_dark), Icons.Outlined.DarkMode)
            ).forEach { (mode, label, icon) ->
                ExpressiveChip(
                    label = label,
                    icon = icon,
                    selected = state.themeMode == mode,
                    onClick = { onAction(AppAction.SetThemeMode(mode)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Group 2: Dark Mode Options (Strictly separated)
    val darkOptionsReason = when {
        !isDarkThemeActive -> "Disabled because Light Mode is active. Switch Theme Mode to Dark (or System in dark mode) to customize Dark Mode surfaces."
        state.isMonochrome -> "Disabled because Absolute Black & White locks Dark Mode to pure #000000 black."
        else -> null
    }
    val darkSurfaceEnabled = isDarkThemeActive && !state.isMonochrome

    LookAndFeelSectionHeader(
        title = stringResource(R.string.post_dark_options),
        subtitle = if (isDarkThemeActive) "Active · Customize Dusk charcoal or AMOLED pure black" else "Inactive · Switch to Dark Mode to enable",
        badgeText = if (isDarkThemeActive) "Active" else "Disabled",
        badgeActive = isDarkThemeActive
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.container)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (darkOptionsReason != null) {
            DisabledReasonBanner(
                reason = darkOptionsReason,
                actionLabel = if (!isDarkThemeActive) "Switch to Dark" else null,
                onActionClick = if (!isDarkThemeActive) {
                    { onAction(AppAction.SetThemeMode(ThemeMode.DARK)) }
                } else null
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.post_dark_surface),
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (darkSurfaceEnabled) colors.text else colors.text.copy(alpha = 0.45f)
                    )
                    Text(
                        text = when {
                            !isDarkThemeActive -> "Disabled in Light Mode — requires Dark Mode"
                            state.isMonochrome -> "Locked to pure black by Monochrome mode"
                            state.darkSurfaceStyle == DarkSurfaceStyle.AMOLED -> "AMOLED pure #000000 black background active"
                            else -> "Warm Dusk charcoal surfaces active"
                        },
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted.copy(alpha = if (darkSurfaceEnabled) 1f else 0.55f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpressiveChip(
                    label = stringResource(R.string.post_warm_dusk),
                    icon = Icons.Outlined.NightsStay,
                    selected = state.darkSurfaceStyle == DarkSurfaceStyle.STANDARD,
                    enabled = darkSurfaceEnabled,
                    onClick = { onAction(AppAction.SetDarkSurfaceStyle(DarkSurfaceStyle.STANDARD)) },
                    modifier = Modifier.weight(1f)
                )
                ExpressiveChip(
                    label = stringResource(R.string.post_amoled_black),
                    icon = Icons.Outlined.Contrast,
                    selected = state.darkSurfaceStyle == DarkSurfaceStyle.AMOLED,
                    enabled = darkSurfaceEnabled,
                    onClick = { onAction(AppAction.SetDarkSurfaceStyle(DarkSurfaceStyle.AMOLED)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Group 3: Light Mode Options (Strictly separated)
    val lightOptionsReason = when {
        isDarkThemeActive -> "Disabled because Dark Mode is active. Switch Theme Mode to Light (or System in light mode) to customize Light Mode surfaces."
        state.isMonochrome -> "Disabled because Absolute Black & White locks Light Mode to pure #FFFFFF white."
        else -> null
    }
    val lightSurfaceEnabled = !isDarkThemeActive && !state.isMonochrome

    LookAndFeelSectionHeader(
        title = stringResource(R.string.post_light_options),
        subtitle = if (!isDarkThemeActive) "Active · Customize Warm Paper or Crisp White surfaces" else "Inactive · Switch to Light Mode to enable",
        badgeText = if (!isDarkThemeActive) "Active" else "Disabled",
        badgeActive = !isDarkThemeActive
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.container)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (lightOptionsReason != null) {
            DisabledReasonBanner(
                reason = lightOptionsReason,
                actionLabel = if (isDarkThemeActive) "Switch to Light" else null,
                onActionClick = if (isDarkThemeActive) {
                    { onAction(AppAction.SetThemeMode(ThemeMode.LIGHT)) }
                } else null
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.post_light_surface_style),
                fontFamily = LocalAppFont.current,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (lightSurfaceEnabled) colors.text else colors.text.copy(alpha = 0.45f)
            )
            Text(
                text = when {
                    isDarkThemeActive -> "Disabled in Dark Mode — requires Light Mode"
                    state.isMonochrome -> "Locked to pure white by Monochrome mode"
                    state.lightSurfaceStyle == LightSurfaceStyle.CRISP -> "Crisp #FFFFFF pure white background active"
                    else -> "Soft warm alabaster paper surfaces active"
                },
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted.copy(alpha = if (lightSurfaceEnabled) 1f else 0.55f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpressiveChip(
                    label = stringResource(R.string.post_warm_paper_title),
                    icon = Icons.Outlined.WbSunny,
                    selected = state.lightSurfaceStyle == LightSurfaceStyle.WARM,
                    enabled = lightSurfaceEnabled,
                    onClick = { onAction(AppAction.SetLightSurfaceStyle(LightSurfaceStyle.WARM)) },
                    modifier = Modifier.weight(1f)
                )
                ExpressiveChip(
                    label = stringResource(R.string.post_crisp_white_title),
                    icon = Icons.Outlined.LightMode,
                    selected = state.lightSurfaceStyle == LightSurfaceStyle.CRISP,
                    enabled = lightSurfaceEnabled,
                    onClick = { onAction(AppAction.SetLightSurfaceStyle(LightSurfaceStyle.CRISP)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Group 4: Color & Accent
    LookAndFeelSectionHeader(
        title = stringResource(R.string.post_colors_accent),
        subtitle = stringResource(R.string.post_colors_accent_sub)
    )

    val accentEnabled = !state.isMonochrome && !state.useDynamicSystemTheme
    val accentDisabledReason = when {
        state.isMonochrome -> "Disabled because Absolute Black & White (Monochrome) removes all accent colors."
        state.useDynamicSystemTheme -> "Disabled because Material You Dynamic Theme automatically derives accent colors from your wallpaper."
        else -> null
    }
    val brightnessEnabled = !state.isMonochrome &&
        !(isDarkThemeActive && state.darkSurfaceStyle == DarkSurfaceStyle.AMOLED) &&
        !(!isDarkThemeActive && state.lightSurfaceStyle == LightSurfaceStyle.CRISP)
    val brightnessDisabledReason = when {
        state.isMonochrome -> "Disabled: Monochrome uses fixed pure black & white contrast."
        isDarkThemeActive && state.darkSurfaceStyle == DarkSurfaceStyle.AMOLED -> "Disabled: AMOLED Black locks background brightness to #000000."
        !isDarkThemeActive && state.lightSurfaceStyle == LightSurfaceStyle.CRISP -> "Disabled: Crisp White locks background brightness to #FFFFFF."
        else -> "Fine-tune background & card contrast"
    }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val c0 = orionSegmentedShape(0, 5)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(c0)
                .background(colors.container)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.monochrome_black_white),
                    fontFamily = LocalAppFont.current,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.text
                )
                Text(
                    text = stringResource(R.string.monochrome_black_white_subtitle),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = colors.muted
                )
            }
            ExpressiveSwitch(
                checked = state.isMonochrome,
                onCheckedChange = { onAction(AppAction.SetMonochromeTheme(it)) }
            )
        }

        val c1 = orionSegmentedShape(1, 5)
        val dynamicEnabled = !state.isMonochrome
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(c1)
                .background(colors.container)
                .then(
                    if (!dynamicEnabled) {
                        Modifier.clickable {
                            onAction(AppAction.ShowToast(context.getString(R.string.post_material_you_disabled)))
                        }
                    } else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.dynamic_color_label),
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (dynamicEnabled) colors.text else colors.text.copy(alpha = 0.45f)
                    )
                    Text(
                        text = if (dynamicEnabled) {
                            stringResource(R.string.use_system_theme_color)
                        } else {
                            "Disabled: Turn off Absolute Black & White to use wallpaper colors"
                        },
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted.copy(alpha = if (dynamicEnabled) 1f else 0.55f)
                    )
                }
                ExpressiveSwitch(
                    checked = state.useDynamicSystemTheme,
                    onCheckedChange = { onAction(AppAction.SetDynamicSystemTheme(it)) },
                    enabled = dynamicEnabled
                )
            }

            if (state.useDynamicSystemTheme && dynamicEnabled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.card)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                    )
                    Text(
                        text = stringResource(R.string.set_wallpaper_accent_applied),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text
                    )
                }
            }
        }

        val c2 = orionSegmentedShape(2, 5)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(c2)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.set_accent_color),
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (accentEnabled) colors.text else colors.muted.copy(alpha = 0.55f)
            )
            if (accentDisabledReason != null) {
                Text(
                    text = accentDisabledReason,
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = colors.muted.copy(alpha = 0.75f)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val presets = listOf(14f, 262f, 178f, 44f, 340f, 104f, 210f, 290f, 150f, 32f)
                presets.forEach { hue ->
                    val color = hsl(hue, 65f, 66f)
                    val isActive = abs(state.themeHue - hue) < 1f && accentEnabled
                    val cookieShape = rememberIconShape(lobes = 8, amplitude = 0.08f)

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(cookieShape)
                            .background(if (accentEnabled) color else color.copy(alpha = 0.30f))
                            .clickable {
                                if (accentEnabled) {
                                    onAction(AppAction.SetThemeHue(hue))
                                } else {
                                    onAction(AppAction.ShowToast(accentDisabledReason ?: "Accent presets are currently disabled"))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isActive) {
                            Icon(Icons.Default.Check, contentDescription = stringResource(R.string.common_selected), tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        val c3 = orionSegmentedShape(3, 5)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(c3)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.post_custom_hue),
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (accentEnabled) colors.text else colors.muted.copy(alpha = 0.55f)
                    )
                    if (accentDisabledReason != null) {
                        Text(
                            text = accentDisabledReason,
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            color = colors.muted.copy(alpha = 0.75f)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(hsl(state.themeHue, 68f, 62f).copy(alpha = if (accentEnabled) 1f else 0.35f))
                    )
                    Text(
                        text = "${state.themeHue.toInt()}°",
                        fontFamily = LocalAppFont.current,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.muted.copy(alpha = if (accentEnabled) 1f else 0.5f)
                    )
                }
            }
            ExpressiveSlider(
                value = state.themeHue.coerceIn(0f, 360f),
                onValueChange = { onAction(AppAction.SetThemeHue(it)) },
                valueRange = 0f..360f,
                enabled = accentEnabled
            )
        }

        val c4 = orionSegmentedShape(4, 5)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(c4)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.post_surface_balance),
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (brightnessEnabled) colors.text else colors.muted.copy(alpha = 0.55f)
                    )
                    Text(
                        text = brightnessDisabledReason,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted.copy(alpha = if (brightnessEnabled) 1f else 0.75f)
                    )
                }
                Text(
                    text = "%+.0f".format(state.themeLightnessOffset),
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent.copy(alpha = if (brightnessEnabled) 1f else 0.45f)
                )
            }
            ExpressiveSlider(
                value = state.themeLightnessOffset.coerceIn(-10f, 10f),
                onValueChange = { onAction(AppAction.SetThemeLightnessOffset(it)) },
                valueRange = -10f..10f,
                enabled = brightnessEnabled
            )
        }
    }

    // Group 5: Canvas & Cards
    LookAndFeelSectionHeader(
        title = stringResource(R.string.post_canvas_cards),
        subtitle = stringResource(R.string.post_canvas_cards_sub)
    )

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val cv0 = orionSegmentedShape(0, 2)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cv0)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.post_background_canvas),
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackgroundStyle.entries.forEach { bgStyle ->
                    ExpressiveChip(
                        label = bgStyle.label,
                        selected = state.backgroundStyle == bgStyle,
                        onClick = { onAction(AppAction.SetBackgroundStyle(bgStyle)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val cv1 = orionSegmentedShape(1, 2)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cv1)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.post_card_border),
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CardSurfaceStyle.entries.forEach { cardStyle ->
                    ExpressiveChip(
                        label = cardStyle.label,
                        selected = state.cardSurfaceStyle == cardStyle,
                        onClick = { onAction(AppAction.SetCardSurfaceStyle(cardStyle)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // Group 3: Icons & Typography
    LookAndFeelSectionHeader(
        title = stringResource(R.string.post_icons_typography),
        subtitle = stringResource(R.string.post_icons_typography_sub)
    )

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val g3a = orionSegmentedShape(0, 6)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g3a)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.set_icon_shape),
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconShapeType.selectableShapes.forEach { shapeType ->
                    val isSelected = state.iconShapeSetting == shapeType
                    val previewShape = IconShapes.forType(shapeType)

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onAction(AppAction.SetIconShape(shapeType)) }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(previewShape)
                                .background(colors.accent)
                                .then(if (isSelected) Modifier.border(2.dp, colors.text, previewShape) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(Icons.Default.Check, contentDescription = stringResource(R.string.common_selected), tint = colors.ink, modifier = Modifier.size(18.dp))
                            } else if (shapeType == IconShapeType.AUTO) {
                                Icon(Icons.Outlined.Casino, contentDescription = stringResource(R.string.set_auto), tint = colors.ink.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            text = shapeType.label,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = LocalAppFont.current,
                            color = if (isSelected) colors.text else colors.muted,
                            maxLines = 1
                        )
                    }
                }
            }
            if (state.iconShapeSetting == IconShapeType.AUTO) {
                Text(
                    text = stringResource(R.string.set_auto_desc),
                    fontSize = 12.sp,
                    fontFamily = LocalAppFont.current,
                    color = colors.muted
                )
            }
        }

        val g3b = orionSegmentedShape(1, 6)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g3b)
                .background(colors.container)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.set_invert_text), fontFamily = LocalAppFont.current, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.text)
                Text(stringResource(R.string.set_invert_text_sub), fontFamily = LocalAppFont.current, fontSize = 12.sp, color = colors.muted)
            }
            ExpressiveSwitch(
                checked = state.invertText,
                onCheckedChange = { onAction(AppAction.SetInvertText(it)) }
            )
        }

        val g3c = orionSegmentedShape(2, 6)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g3c)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.set_font_style), fontFamily = LocalAppFont.current, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Outfit", "System", "Skyline Ledger", "Roboto", "Google Sans", "Poppins", "Monospace").forEach { style ->
                    ExpressiveChip(
                        label = style,
                        selected = state.fontStyle == style,
                        onClick = { onAction(AppAction.SetFontStyle(style)) }
                    )
                }
            }
        }

        val g3d = orionSegmentedShape(3, 6)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g3d)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Text formatting", fontFamily = LocalAppFont.current, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Bold", "Italics", "Underline", "Strikethrough").forEach { dec ->
                    ExpressiveChip(
                        label = dec,
                        selected = state.textDecorations.contains(dec),
                        onClick = { onAction(AppAction.ToggleTextDecoration(dec)) }
                    )
                }
            }
        }

        val g3e = orionSegmentedShape(4, 6)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g3e)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Title text scale", fontFamily = LocalAppFont.current, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text("%.2fx".format(state.mainTextScale), fontFamily = LocalAppFont.current, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
            }
            ExpressiveSlider(
                value = state.mainTextScale.coerceIn(0.85f, 1.25f),
                onValueChange = { onAction(AppAction.SetMainTextScale(it)) },
                valueRange = 0.85f..1.25f
            )
        }

        val g3f = orionSegmentedShape(5, 6)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g3f)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Subtitle text scale", fontFamily = LocalAppFont.current, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text("%.2fx".format(state.subTextScale), fontFamily = LocalAppFont.current, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
            }
            ExpressiveSlider(
                value = state.subTextScale.coerceIn(0.85f, 1.25f),
                onValueChange = { onAction(AppAction.SetSubTextScale(it)) },
                valueRange = 0.85f..1.25f
            )
        }
    }

    // Group 4: Layout & Navigation
    LookAndFeelSectionHeader(
        title = stringResource(R.string.post_layout_navigation),
        subtitle = stringResource(R.string.post_layout_navigation_sub)
    )

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val g4s0 = orionSegmentedShape(0, 7)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g4s0)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("List spacing & density", fontFamily = LocalAppFont.current, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ListDensity.entries.forEach { density ->
                    ExpressiveChip(
                        label = density.label,
                        selected = state.listDensity == density,
                        onClick = { onAction(AppAction.SetListDensity(density)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val g4s1 = orionSegmentedShape(1, 7)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g4s1)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.set_corner_roundness), fontFamily = LocalAppFont.current, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text("${(state.cornerRoundness * 100).toInt()}%", fontFamily = LocalAppFont.current, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CropSquare, contentDescription = null, tint = colors.muted, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                ExpressiveSlider(
                    value = state.cornerRoundness,
                    onValueChange = { onAction(AppAction.SetCornerRoundness(it)) },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(Icons.Default.Lens, contentDescription = null, tint = colors.muted, modifier = Modifier.size(18.dp))
            }
        }

        val g4s2 = orionSegmentedShape(2, 7)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g4s2)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.set_default_view_mode), fontFamily = LocalAppFont.current, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpressiveChip(
                    label = stringResource(R.string.set_view_list),
                    icon = Icons.AutoMirrored.Outlined.ViewList,
                    selected = state.isListMode,
                    onClick = { if (!state.isListMode) onAction(AppAction.SetListMode(true)) },
                    modifier = Modifier.weight(1f)
                )
                ExpressiveChip(
                    label = stringResource(R.string.set_view_grid),
                    icon = Icons.Outlined.GridView,
                    selected = !state.isListMode,
                    onClick = { if (state.isListMode) onAction(AppAction.SetListMode(false)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        val g4s3 = orionSegmentedShape(3, 7)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g4s3)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.set_grid_columns), fontFamily = LocalAppFont.current, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text(stringResource(R.string.post_grid_columns_count, state.gridColumns), fontFamily = LocalAppFont.current, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
            }
            ExpressiveSlider(
                value = state.gridColumns.toFloat(),
                onValueChange = {
                    val rounded = round(it).toInt().coerceIn(2, 4)
                    if (rounded != state.gridColumns) onAction(AppAction.SetGridColumns(rounded))
                },
                valueRange = 2f..4f,
                steps = 1,
                modifier = Modifier.fillMaxWidth()
            )
        }

        val g4s4 = orionSegmentedShape(4, 7)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g4s4)
                .background(colors.container)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Show navigation labels", fontFamily = LocalAppFont.current, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.text)
                Text("Display active tab text inside bottom dock", fontFamily = LocalAppFont.current, fontSize = 12.sp, color = colors.muted)
            }
            ExpressiveSwitch(
                checked = state.showNavLabels,
                onCheckedChange = { onAction(AppAction.SetShowNavLabels(it)) }
            )
        }

        val g4s5 = orionSegmentedShape(5, 7)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g4s5)
                .background(colors.container)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Show file extensions", fontFamily = LocalAppFont.current, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.text)
                Text("Include .pdf, .jpg, .zip suffixes in lists", fontFamily = LocalAppFont.current, fontSize = 12.sp, color = colors.muted)
            }
            ExpressiveSwitch(
                checked = state.showFileExtensions,
                onCheckedChange = { onAction(AppAction.SetShowFileExtensions(it)) }
            )
        }

        val g4s6 = orionSegmentedShape(6, 7)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(g4s6)
                .background(colors.container)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_hidden_files), fontFamily = LocalAppFont.current, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.text)
                Text(stringResource(R.string.settings_hidden_files_desc), fontFamily = LocalAppFont.current, fontSize = 12.sp, color = colors.muted)
            }
            ExpressiveSwitch(
                checked = state.showHiddenFiles,
                onCheckedChange = { onAction(AppAction.SetShowHiddenFiles(it)) }
            )
        }
    }

    Spacer(modifier = Modifier.height(2.dp))

    // Group 5: Reset Look & Feel
    val (resetBg, resetFg) = orionTonal(ExpressiveTokens.OrionRose)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .orionSpringClick(RoundedCornerShape(22.dp)) {
                onAction(AppAction.ResetLookAndFeel)
                onAction(AppAction.ShowToast(context.getString(R.string.post_appearance_reset_done)))
            }
            .background(resetBg, RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(resetFg.copy(alpha = 0.14f), OrionShapes.Cookie9Shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.RestartAlt,
                contentDescription = null,
                tint = resetFg,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.post_reset_appearance),
                fontFamily = LocalAppFont.current,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = resetFg
            )
            Text(
                text = stringResource(R.string.post_reset_appearance_sub),
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = resetFg.copy(alpha = 0.8f)
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = resetFg.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun LookAndFeelSectionHeader(
    title: String,
    subtitle: String,
    badgeText: String? = null,
    badgeActive: Boolean = true
) {
    val colors = ExpressiveTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 0.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text
            )
            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (badgeActive) colors.accent.copy(alpha = 0.16f)
                            else colors.card
                        )
                        .padding(horizontal = 9.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (badgeActive) colors.accent else colors.muted
                    )
                }
            }
        }
        Text(
            text = subtitle,
            fontFamily = LocalAppFont.current,
            fontSize = 12.sp,
            color = colors.muted
        )
    }
}

@Composable
private fun DisabledReasonBanner(
    reason: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = colors.muted,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = reason,
            fontFamily = LocalAppFont.current,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = colors.muted,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onActionClick != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.16f))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = actionLabel,
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// SUB-PAGE 2: SECURITY
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsSecurityContent(state: AppState, onAction: (AppAction) -> Unit) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sift_prefs", Context.MODE_PRIVATE) }
    var oldPassword by remember { mutableStateOf("") }
    var currentPassword by remember { mutableStateOf("") }
    var biometricEnabled by remember(state.isBiometricEnabled) {
        mutableStateOf(state.isBiometricEnabled || prefs.getBoolean("lock_biometric_enabled", false))
    }
    val biometricAvailability = remember { checkBiometricAvailability(context) }
    val canUseDeviceCred = remember { canAuthenticateDeviceCredential(context) }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val topShape = orionSegmentedShape(0, 3)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(topShape)
                .background(colors.container)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.set_lock_password),
                    fontFamily = LocalAppFont.current,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )
                if (state.isDefaultLockPassword) {
                    Text(
                        text = stringResource(R.string.set_lock_password_sub),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted
                    )
                }
            }

            OutlinedTextField(
                value = oldPassword,
                onValueChange = { oldPassword = it },
                label = { Text(stringResource(R.string.old_password_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.card,
                    unfocusedContainerColor = colors.card,
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.line.copy(alpha = colors.lineAlpha),
                    focusedTextColor = colors.text,
                    unfocusedTextColor = colors.text
                ),
                visualTransformation = PasswordVisualTransformation()
            )

            OutlinedTextField(
                value = currentPassword,
                onValueChange = { currentPassword = it },
                label = { Text(stringResource(R.string.set_new_password_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.card,
                    unfocusedContainerColor = colors.card,
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.line.copy(alpha = colors.lineAlpha),
                    focusedTextColor = colors.text,
                    unfocusedTextColor = colors.text
                ),
                visualTransformation = PasswordVisualTransformation()
            )

            if (state.securitySettingsErrorMessage != null) {
                Text(
                    text = state.securitySettingsErrorMessage,
                    color = ExpressiveTokens.OrionRose,
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp
                )
            }

            Button(
                onClick = {
                    if (currentPassword.isNotEmpty() && oldPassword.isNotEmpty()) {
                        onAction(AppAction.UpdateGlobalPassword(oldPassword, currentPassword))
                        oldPassword = ""
                        currentPassword = ""
                    } else {
                        onAction(AppAction.ShowToast(context.getString(R.string.msg_enter_both_passwords)))
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.ink
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(stringResource(R.string.set_update_password), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
            }
        }

        val midShape = orionSegmentedShape(1, 3)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(midShape)
                .background(colors.container)
                .clickable {
                    onAction(AppAction.SetAppLockEnabled(!state.isAppLockEnabled))
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = Icons.Outlined.PhonelinkLock,
                    accent = ExpressiveTokens.OrionBlue,
                    size = 40.dp,
                    shape = OrionShapes.Cookie9Shape
                )
                Column {
                    Text(
                        text = stringResource(R.string.set_app_lock),
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text
                    )
                    Text(
                        text = stringResource(R.string.set_app_lock_sub),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted
                    )
                }
            }
            ExpressiveSwitch(
                checked = state.isAppLockEnabled,
                onCheckedChange = { onAction(AppAction.SetAppLockEnabled(it)) }
            )
        }

        val biometricSubtitle = when {
            biometricAvailability == BiometricAvailability.READY ->
                "Use fingerprint for App Lock, Vault & locked files"
            canUseDeviceCred ->
                stringResource(R.string.set_bio_not_enrolled_lock)
            biometricAvailability == BiometricAvailability.NOT_ENROLLED ->
                stringResource(R.string.set_bio_not_enrolled)
            else ->
                "Biometric sensor unavailable on this device"
        }

        val onToggleBiometric: (Boolean) -> Unit = { enabled ->
            if (enabled && biometricAvailability != BiometricAvailability.READY && !canUseDeviceCred) {
                val msg = if (biometricAvailability == BiometricAvailability.NOT_ENROLLED) {
                    "Add a fingerprint in your device Settings first"
                } else {
                    "Biometric hardware is unavailable on this device"
                }
                onAction(AppAction.ShowToast(msg))
            } else {
                biometricEnabled = enabled
                prefs.edit().putBoolean("lock_biometric_enabled", enabled).apply()
                onAction(AppAction.SetBiometricEnabled(enabled))
            }
        }

        val bottomShape = orionSegmentedShape(2, 3)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(bottomShape)
                .background(colors.container)
                .clickable { onToggleBiometric(!biometricEnabled) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = Icons.Outlined.Fingerprint,
                    accent = ExpressiveTokens.OrionIndigo,
                    size = 40.dp,
                    shape = OrionShapes.Cookie6Shape
                )
                Column {
                    Text(
                        stringResource(R.string.enable_fingerprint_access),
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text
                    )
                    Text(
                        biometricSubtitle,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted
                    )
                }
            }
            ExpressiveSwitch(
                checked = biometricEnabled,
                onCheckedChange = onToggleBiometric
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// SUB-PAGE 3: FILE ORGANISER
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsOrganiserContent(
    state: AppState,
    launcher: androidx.activity.result.ActivityResultLauncher<android.net.Uri?>,
    currentCategory: MutableState<String?>
) {
    val colors = ExpressiveTheme.colors
    val paths = listOf(
        Triple("Docs", stringResource(R.string.cat_documents) to state.orgDestDocs, ExpressiveTokens.OrionBlue to Icons.Outlined.Description),
        Triple("Images", stringResource(R.string.cat_images) to state.orgDestImages, ExpressiveTokens.OrionAmber to Icons.Outlined.Image),
        Triple("Apks", stringResource(R.string.cat_apps) to state.orgDestApks, ExpressiveTokens.OrionGreen to Icons.Outlined.Android),
        Triple("Music", stringResource(R.string.cat_audio) to state.orgDestMusic, ExpressiveTokens.OrionPurple to Icons.Outlined.MusicNote),
        Triple("Videos", stringResource(R.string.cat_videos) to state.orgDestVideos, ExpressiveTokens.OrionRose to Icons.Outlined.VideoFile)
    )

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        paths.forEachIndexed { idx, (cat, info, visual) ->
            val (label, pathValue) = info
            val (accent, icon) = visual
            val shape = orionSegmentedShape(idx, paths.size)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.container)
                    .clickable {
                        currentCategory.value = cat
                        launcher.launch(null)
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrionTonalIcon(
                    icon = icon,
                    accent = accent,
                    size = 40.dp,
                    shape = OrionShapes.Cookie6Shape
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = pathValue.ifEmpty { "Not set" },
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.set_change_folder),
                    tint = colors.muted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// SUB-PAGE 4: SEND & RECEIVE (NEARBY SHARE)
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsNearbyShareContent(
    state: AppState,
    onAction: (AppAction) -> Unit,
    folderLauncher: androidx.activity.result.ActivityResultLauncher<android.net.Uri?>
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var showNameDialog by remember { mutableStateOf(false) }
    var tempDeviceName by remember(state.nearbyDeviceName) { mutableStateOf(state.nearbyDeviceName) }

    val defaultPath = "${Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path}/FILOReceived"
    val displayPath = state.nearbyReceivePath.ifEmpty { defaultPath }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // 1. Device Visible Name
        val s0 = orionSegmentedShape(0, 3)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(s0)
                .background(colors.container)
                .clickable {
                    tempDeviceName = state.nearbyDeviceName.ifEmpty { "${Build.MANUFACTURER} ${Build.MODEL}" }
                    showNameDialog = true
                }
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrionTonalIcon(
                icon = Icons.Outlined.Badge,
                accent = ExpressiveTokens.OrionTeal,
                size = 42.dp,
                shape = OrionShapes.Cookie6Shape
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.set_device_visible_name), fontFamily = LocalAppFont.current, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
                Text(
                    text = state.nearbyDeviceName.ifEmpty { "${Build.MANUFACTURER} ${Build.MODEL}" },
                    fontFamily = LocalAppFont.current,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.set_device_visible_name_sub),
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    color = colors.muted
                )
            }
            Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.set_edit_device_name), tint = colors.accent, modifier = Modifier.size(18.dp))
        }

        // 2. Received Files Destination
        val s1 = orionSegmentedShape(1, 3)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(s1)
                .background(colors.container)
                .padding(16.dp)
        ) {
            Text(stringResource(R.string.set_received_files_location), fontFamily = LocalAppFont.current, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = displayPath,
                fontFamily = LocalAppFont.current,
                fontSize = 13.5.sp,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.set_received_files_location_sub),
                fontFamily = LocalAppFont.current,
                fontSize = 11.5.sp,
                color = colors.muted
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { folderLauncher.launch(null) },
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.set_change_folder), fontFamily = LocalAppFont.current, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }

                if (state.nearbyReceivePath.isNotEmpty() && state.nearbyReceivePath != defaultPath) {
                    OutlinedButton(
                        onClick = {
                            onAction(AppAction.NearbyShareAction.SetReceivePath(defaultPath))
                            onAction(AppAction.ShowToast(context.getString(R.string.msg_reset_download_folder)))
                        },
                        modifier = Modifier.height(40.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(stringResource(R.string.set_reset), fontFamily = LocalAppFont.current, fontSize = 12.5.sp, color = colors.muted)
                    }
                }
            }
        }

        // 3. Ask before receiving
        val s2 = orionSegmentedShape(2, 3)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(s2)
                .background(colors.container)
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.set_ask_before_receiving), fontFamily = LocalAppFont.current, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.text)
                Text(
                    text = if (state.nearbyAskBeforeReceiving)
                        stringResource(R.string.set_ask_before_receiving_sub)
                    else
                        "Directly accepts and saves files without asking",
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = colors.muted
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            ExpressiveSwitch(
                checked = state.nearbyAskBeforeReceiving,
                onCheckedChange = { onAction(AppAction.NearbyShareAction.SetAskBeforeReceiving(it)) }
            )
        }
    }

    if (showNameDialog) {
        GradientAlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = {
                Text(stringResource(R.string.set_change_device_name_title), fontFamily = LocalAppFont.current, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.set_change_device_name_msg),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        color = colors.muted
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = tempDeviceName,
                        onValueChange = { tempDeviceName = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.set_device_name), color = colors.muted) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.card,
                            unfocusedContainerColor = colors.card,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.line.copy(alpha = colors.lineAlpha),
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = tempDeviceName.trim()
                        if (trimmed.isNotEmpty()) {
                            onAction(AppAction.NearbyShareAction.SetDeviceName(trimmed))
                            onAction(AppAction.ShowToast(context.getString(R.string.msg_device_name_updated, trimmed)))
                            showNameDialog = false
                        } else {
                            onAction(AppAction.ShowToast(context.getString(R.string.msg_device_name_empty)))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink),
                    shape = CircleShape
                ) {
                    Text(stringResource(R.string.save_action), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) {
                    Text(stringResource(R.string.cancel), color = colors.muted)
                }
            }
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// SUB-PAGE 5: VIEWERS & MUSIC PLAYER
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsViewersContent(state: AppState, onAction: (AppAction) -> Unit) {
    val rows = listOf(
        Triple(stringResource(R.string.viewer_text_pdf), state.viewerTextPdf, "Text/PDF"),
        Triple(stringResource(R.string.viewer_music), state.viewerMusic, "Music"),
        Triple(stringResource(R.string.viewer_image), state.viewerImage, "Image"),
        Triple(stringResource(R.string.viewer_video), state.viewerVideo, "Video")
    )
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        rows.forEachIndexed { idx, (label, current, key) ->
            ExpressiveViewerRow(
                label = label,
                currentValue = current,
                index = idx,
                total = rows.size,
                onValueChange = { onAction(AppAction.SetViewerPreference(key, it)) }
            )
        }
    }
}

@Composable
private fun ExpressiveViewerRow(
    label: String,
    currentValue: String,
    index: Int,
    total: Int,
    onValueChange: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    var expanded by remember { mutableStateOf(false) }
    val shape = orionSegmentedShape(index, total)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.container)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontFamily = LocalAppFont.current, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.text)

        // Stored values are stable English keys; map them to localised labels for display only.
        val inAppLabel = stringResource(R.string.in_app_viewer)
        val externalLabel = stringResource(R.string.device_default_viewer)
        val displayValue = when (currentValue) {
            "In-app" -> inAppLabel
            "External", "Device default" -> externalLabel
            else -> currentValue
        }
        Box {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                    .clickable { expanded = true }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(displayValue, fontFamily = LocalAppFont.current, fontSize = 13.sp, color = colors.text)
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = colors.muted, modifier = Modifier.size(16.dp))
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = colors.card
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.in_app_viewer), fontFamily = LocalAppFont.current, color = colors.text) },
                    onClick = { onValueChange("In-app"); expanded = false }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.device_default_viewer), fontFamily = LocalAppFont.current, color = colors.text) },
                    onClick = { onValueChange("Device default"); expanded = false }
                )
            }
        }
    }
}

@Composable
private fun SettingsMusicPlayerContent(
    state: AppState,
    onAction: (AppAction) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.container)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text(
                text = stringResource(R.string.settings_mini_player_auto_close),
                fontFamily = LocalAppFont.current,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = colors.text
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.settings_mini_player_auto_close_desc),
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted
            )
        }

        val options = listOf(
            0 to stringResource(R.string.auto_close_never),
            5 to stringResource(R.string.auto_close_5s),
            10 to stringResource(R.string.auto_close_10s),
            30 to stringResource(R.string.auto_close_30s)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (seconds, label) ->
                val isSelected = state.miniPlayerAutoCloseSeconds == seconds
                OrionChoicePill(
                    selected = isSelected,
                    label = label,
                    onClick = { onAction(AppAction.SetMiniPlayerAutoCloseSeconds(seconds)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// SUB-PAGE 6: LANGUAGE & HAPTICS
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsHapticsCard(state: AppState, onAction: (AppAction) -> Unit) {
    val colors = ExpressiveTheme.colors
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.container)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OrionTonalIcon(
                icon = Icons.Outlined.Vibration,
                accent = ExpressiveTokens.OrionAmber,
                size = 42.dp,
                shape = OrionShapes.Cookie6Shape
            )
            Column {
                Text(
                    text = stringResource(R.string.settings_vibration),
                    fontFamily = LocalAppFont.current,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )
                Text(
                    text = stringResource(R.string.settings_vibration_desc),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = colors.muted
                )
            }
        }
        ExpressiveSwitch(
            checked = state.haptics.masterEnabled,
            onCheckedChange = { onAction(AppAction.ToggleHapticsMaster(it)) }
        )
    }
}

@Composable
private fun SettingsLanguageContent(
    currentLanguage: String,
    onSelectLanguage: (String) -> Unit,
    onHaptic: () -> Unit
) {
    val total = 1 + AppLanguages.SUPPORTED_LANGUAGES.size
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        val isDefaultSelected = currentLanguage == "device_default" || currentLanguage.isBlank()
        LanguageOptionRow(
            nativeName = stringResource(R.string.settings_language_default),
            englishGloss = null,
            isSelected = isDefaultSelected,
            index = 0,
            total = total,
            onClick = {
                if (!isDefaultSelected) {
                    onHaptic()
                    onSelectLanguage("device_default")
                }
            }
        )

        AppLanguages.SUPPORTED_LANGUAGES.forEachIndexed { idx, lang ->
            val isSelected = currentLanguage.equals(lang.tag, ignoreCase = true)
            LanguageOptionRow(
                nativeName = lang.nativeName,
                englishGloss = lang.englishGloss,
                isSelected = isSelected,
                index = idx + 1,
                total = total,
                onClick = {
                    if (!isSelected) {
                        onHaptic()
                        onSelectLanguage(lang.tag)
                    }
                }
            )
        }
    }
}

@Composable
private fun LanguageOptionRow(
    nativeName: String,
    englishGloss: String?,
    isSelected: Boolean,
    index: Int,
    total: Int,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val shape = orionSegmentedShape(index, total, selected = isSelected)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isSelected) colors.accent else colors.container)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = nativeName,
                fontSize = 15.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                fontFamily = LocalAppFont.current,
                color = if (isSelected) colors.ink else colors.text
            )
            if (englishGloss != null) {
                Text(
                    text = englishGloss,
                    fontSize = 12.sp,
                    fontFamily = LocalAppFont.current,
                    color = if (isSelected) colors.ink.copy(alpha = 0.78f) else colors.muted
                )
            }
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(R.string.common_selected),
                tint = colors.ink,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// SUB-PAGE 7: ABOUT FILO
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsAboutContent(onAction: (AppAction) -> Unit) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val developerName = "Rajesh"
    val githubUrl = "https://github.com/Rajesh2215043"
    val emailAddress = "rajeshsakti151@gmail.com"

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        onAction(AppAction.ShowToast(context.getString(R.string.msg_copied, label)))
    }

    fun openUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            copyToClipboard("Link", url)
        }
    }

    fun openEmail(email: String) {
        try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
                putExtra(Intent.EXTRA_SUBJECT, "FILO Feedback")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            copyToClipboard("Email", email)
        }
    }

    // 1. Spotlight Developer Profile Card (Rajesh)
    val (devBg, devFg) = orionTonal(ExpressiveTokens.OrionPurple)
    val spotlightShape = RoundedCornerShape(28.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(spotlightShape)
            .background(colors.container)
            .border(1.5.dp, colors.accent.copy(alpha = 0.32f), spotlightShape)
            .padding(18.dp)
    ) {
        OrionSpinner(
            polygon = OrionShapes.Cookie9Sided,
            color = colors.accent.copy(alpha = 0.06f),
            size = 132.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 28.dp, y = (-26).dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                modifier = Modifier
                    .background(devBg, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.post_creator_developer),
                    fontFamily = LocalAppFont.current,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = devFg
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(
                            Brush.linearGradient(listOf(colors.accent, ExpressiveTokens.OrionPurple)),
                            OrionShapes.Cookie9Shape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "R",
                        fontFamily = LocalAppFont.current,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.ink
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = developerName,
                        fontFamily = LocalAppFont.current,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.text
                    )
                    Text(
                        text = stringResource(R.string.lead_developer_title),
                        fontFamily = LocalAppFont.current,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.accent
                    )
                    Text(
                        text = "Kotlin · Jetpack Compose · Material 3",
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        color = colors.muted
                    )
                }
            }

            Text(
                text = stringResource(R.string.post_developer_intro),
                fontFamily = LocalAppFont.current,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = colors.muted
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AboutActionRow(
                    icon = Icons.Outlined.Code,
                    accent = ExpressiveTokens.OrionBlue,
                    title = "GitHub · Rajesh2215043",
                    subtitle = githubUrl,
                    index = 0,
                    total = 2,
                    onClick = { openUrl(githubUrl) },
                    onCopy = { copyToClipboard("GitHub link", githubUrl) }
                )
                AboutActionRow(
                    icon = Icons.Outlined.Email,
                    accent = ExpressiveTokens.OrionRose,
                    title = "Gmail",
                    subtitle = emailAddress,
                    index = 1,
                    total = 2,
                    onClick = { openEmail(emailAddress) },
                    onCopy = { copyToClipboard("Email address", emailAddress) }
                )
            }
        }
    }

    // 3. Warm Developer Greetings Banner
    val (greetBg, greetFg) = orionTonal(ExpressiveTokens.OrionAmber)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(greetBg)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(greetFg.copy(alpha = 0.14f), OrionShapes.Cookie9Shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.WavingHand,
                    contentDescription = null,
                    tint = greetFg,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.set_warm_greetings, developerName),
                    fontFamily = LocalAppFont.current,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = greetFg
                )
                Text(
                    text = stringResource(R.string.post_thank_you),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = greetFg.copy(alpha = 0.78f)
                )
            }
        }
        Text(
            text = stringResource(R.string.set_about_body),
            fontFamily = LocalAppFont.current,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = greetFg.copy(alpha = 0.88f)
        )
        Row(
            modifier = Modifier
                .orionSpringClick(CircleShape) { openEmail(emailAddress) }
                .background(greetFg.copy(alpha = 0.14f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.MarkEmailRead,
                contentDescription = null,
                tint = greetFg,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.post_send_feedback),
                fontFamily = LocalAppFont.current,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = greetFg
            )
        }
    }

    // 4. Modern 2×2 Essentials Bento Grid
    Text(
        text = stringResource(R.string.post_app_essentials),
        fontFamily = LocalAppFont.current,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = colors.muted,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AboutEssentialTile(
                icon = Icons.Outlined.FolderSpecial,
                accent = ExpressiveTokens.OrionBlue,
                label = stringResource(R.string.post_storage),
                value = "Local & OTG",
                detail = "Direct & SAF access",
                modifier = Modifier.weight(1f)
            )
            AboutEssentialTile(
                icon = Icons.Outlined.VerifiedUser,
                accent = ExpressiveTokens.OrionGreen,
                label = stringResource(R.string.post_privacy),
                value = "100% Offline",
                detail = "Zero ads or tracking",
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AboutEssentialTile(
                icon = Icons.Outlined.Build,
                accent = ExpressiveTokens.OrionPurple,
                label = stringResource(R.string.post_architecture),
                value = "Kotlin + M3",
                detail = "Jetpack Compose",
                modifier = Modifier.weight(1f)
            )
            AboutEssentialTile(
                icon = Icons.Outlined.Gavel,
                accent = ExpressiveTokens.OrionAmber,
                label = stringResource(R.string.post_license),
                value = "MIT License",
                detail = "Open Source",
                modifier = Modifier.weight(1f)
            )
        }
    }

    // Device Environment Strip
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.container)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OrionTonalIcon(
            icon = Icons.Outlined.PhoneAndroid,
            accent = ExpressiveTokens.OrionSky,
            size = 38.dp,
            shape = OrionShapes.Cookie9Shape
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.post_environment),
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted
            )
            Text(
                text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · FILO",
                fontFamily = LocalAppFont.current,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text
            )
        }
    }

    // Footer Greeting
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.container)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(R.string.made_with_love),
            fontFamily = LocalAppFont.current,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.text,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.copyright_notice, 2026),
            fontFamily = LocalAppFont.current,
            fontSize = 12.sp,
            color = colors.muted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AboutEssentialTile(
    icon: ImageVector,
    accent: Color,
    label: String,
    value: String,
    detail: String,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = orionTonal(accent)
    val shape = RoundedCornerShape(22.dp)

    Column(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(fg.copy(alpha = 0.14f), OrionShapes.Cookie9Shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = label,
                fontFamily = LocalAppFont.current,
                fontSize = 11.5.sp,
                color = fg.copy(alpha = 0.78f)
            )
            Text(
                text = value,
                fontFamily = LocalAppFont.current,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detail,
                fontFamily = LocalAppFont.current,
                fontSize = 11.sp,
                color = fg.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AboutActionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    index: Int,
    total: Int,
    onClick: (() -> Unit)?,
    onCopy: (() -> Unit)?
) {
    val colors = ExpressiveTheme.colors
    val shape = orionSegmentedShape(index, total)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OrionTonalIcon(
            icon = icon,
            accent = accent,
            size = 38.dp,
            shape = OrionShapes.Cookie9Shape
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = LocalAppFont.current,
                fontSize = 11.5.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onCopy != null) {
            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = stringResource(R.string.set_copy_title, title),
                    tint = colors.muted,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = stringResource(R.string.set_open_title, title),
                tint = colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
