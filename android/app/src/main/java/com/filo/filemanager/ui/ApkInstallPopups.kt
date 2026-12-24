package com.filo.filemanager.ui

import androidx.compose.foundation.BorderStroke
import com.filo.filemanager.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import com.filo.filemanager.ui.theme.SiftTheme

data class ApkVersionInfo(
    val packageName: String,
    val versionCode: Long,
    val versionName: String
)

enum class LockReason(@androidx.annotation.StringRes val messageRes: Int) {
    NOT_INSTALLED(R.string.apk_lock_not_installed),
    NOT_A_DOWNGRADE(R.string.apk_lock_not_downgrade),
    REQUIRES_SHIZUKU(R.string.apk_shizuku_not_connected),
    NONE(0)
}

data class ModeEvaluation(
    val visible: Boolean = true,
    val enabled: Boolean = true,
    val lockReason: LockReason = LockReason.NONE
)

data class InstallModesResult(
    val normal: ModeEvaluation,
    val downgrade: ModeEvaluation,
    val silent: ModeEvaluation
)

fun evaluateInstallModes(
    selectedApk: ApkVersionInfo,
    installedApp: ApkVersionInfo?,
    shizukuConnected: Boolean
): InstallModesResult {
    val normal = ModeEvaluation(visible = true, enabled = true, lockReason = LockReason.NONE)

    val downgradeVisible = installedApp != null
    val isDowngradeCandidate = installedApp != null && selectedApk.versionCode < installedApp.versionCode

    val downgradeEnabled = isDowngradeCandidate && shizukuConnected
    val downgradeLockReason = when {
        !downgradeVisible -> LockReason.NOT_INSTALLED
        !isDowngradeCandidate -> LockReason.NOT_A_DOWNGRADE
        !shizukuConnected -> LockReason.REQUIRES_SHIZUKU
        else -> LockReason.NONE
    }

    val downgrade = ModeEvaluation(
        visible = downgradeVisible,
        enabled = downgradeEnabled,
        lockReason = downgradeLockReason
    )

    val silent = ModeEvaluation(
        visible = true,
        enabled = shizukuConnected,
        lockReason = if (shizukuConnected) LockReason.NONE else LockReason.REQUIRES_SHIZUKU
    )

    return InstallModesResult(normal, downgrade, silent)
}

@Composable
fun SingleApkInstallPopup(
    appName: String,
    versionText: String,
    modes: InstallModesResult,
    onNormalInstall: () -> Unit,
    onDowngradeInstall: () -> Unit,
    onSilentInstall: () -> Unit,
    onFooterClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    cornerRoundness: Float = 1f
) {
    val colors = ExpressiveTheme.colors
    val showFooter = (!modes.silent.enabled && modes.silent.lockReason == LockReason.REQUIRES_SHIZUKU) ||
        (modes.downgrade.visible && !modes.downgrade.enabled)

    val footerMessage = if (modes.silent.lockReason == LockReason.REQUIRES_SHIZUKU || modes.downgrade.lockReason == LockReason.REQUIRES_SHIZUKU) {
        stringResource(LockReason.REQUIRES_SHIZUKU.messageRes)
    } else if (modes.downgrade.visible && !modes.downgrade.enabled) {
        stringResource(modes.downgrade.lockReason.messageRes)
    } else {
        ""
    }

    val shape = RoundedCornerShape(24.dp)

    Column(
        modifier = modifier
            .width(292.dp)
            .clip(shape)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
    ) {
        Text(
            text = stringResource(R.string.apk_app_version, appName, versionText),
            fontFamily = LocalAppFont.current,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha * 0.7f), thickness = 1.dp)

        InstallRow(
            cornerRoundness = cornerRoundness,
            icon = Icons.Default.ArrowDownward,
            title = stringResource(R.string.apk_normal_install),
            subtitle = stringResource(R.string.apk_normal_install_sub),
            enabled = modes.normal.enabled,
            onClick = { if (modes.normal.enabled) onNormalInstall() }
        )

        if (modes.downgrade.visible) {
            HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha * 0.7f), thickness = 1.dp)
            InstallRow(
                cornerRoundness = cornerRoundness,
                icon = Icons.Default.KeyboardDoubleArrowDown,
                title = stringResource(R.string.apk_downgrade),
                subtitle = stringResource(R.string.apk_downgrade_sub),
                enabled = modes.downgrade.enabled,
                onClick = { if (modes.downgrade.enabled) onDowngradeInstall() }
            )
        }

        if (modes.silent.visible) {
            HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha * 0.7f), thickness = 1.dp)
            InstallRow(
                cornerRoundness = cornerRoundness,
                icon = Icons.Default.Bolt,
                title = stringResource(R.string.apk_silent_install),
                subtitle = stringResource(R.string.apk_silent_install_sub),
                enabled = modes.silent.enabled,
                onClick = { if (modes.silent.enabled) onSilentInstall() }
            )
        }

        if (showFooter && footerMessage.isNotEmpty()) {
            HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha * 0.7f), thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onFooterClick)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.size(8.dp).background(ExpressiveColors.OrionRose, CircleShape))
                Text(
                    text = footerMessage,
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = ExpressiveColors.OrionRose
                )
            }
        }
    }
}

@Composable
fun InstallRow(
    cornerRoundness: Float,
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    trailingContent: @Composable (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    val alpha = if (enabled) 1f else 0.45f
    val (tonalBg, tonalFg) = orionTonal(ExpressiveColors.OrionPurple)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(OrionShapes.Cookie6Shape)
                .background(if (enabled) tonalBg else colors.card),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) tonalFg else colors.muted,
                modifier = Modifier.size(19.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text.copy(alpha = alpha)
            )
            Text(
                text = subtitle,
                fontFamily = LocalAppFont.current,
                fontSize = 11.5.sp,
                color = colors.muted.copy(alpha = alpha)
            )
        }

        if (trailingContent != null) {
            trailingContent()
        } else if (!enabled) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = stringResource(R.string.locked_badge),
                tint = colors.muted.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

data class ParsedApkItem(
    val file: com.filo.filemanager.FileItem,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val isDowngrade: Boolean,
    val installedVersionName: String?,
    val installedVersionCode: Long?
)

data class BatchApkItem(
    val name: String,
    val initial: String,
    val versionTransition: String,
    val note: String? = null,
    val isNoteWarning: Boolean = false,
    val overrideMode: String? = null
)

@Composable
fun BatchCountPill(text: String, isCoral: Boolean, showLock: Boolean = false, cornerRoundness: Float = 1.0f) {
    val accent = if (isCoral) ExpressiveColors.OrionRose else ExpressiveColors.OrionPurple
    val (bgColor, textColor) = orionTonal(accent)
    val colors = ExpressiveTheme.colors

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(bgColor)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = text,
                color = textColor,
                fontFamily = LocalAppFont.current,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (showLock) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = stringResource(R.string.locked_badge),
                tint = colors.muted.copy(alpha = 0.6f),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
fun BatchApkInstallPopup(
    selectedCount: Int,
    normalPillText: String,
    normalPillIsCoral: Boolean,
    downgradePillText: String,
    downgradePillIsCoral: Boolean,
    silentPillText: String,
    silentPillIsCoral: Boolean,
    isShizukuConnected: Boolean,
    onNormalClick: () -> Unit,
    onDowngradeClick: () -> Unit,
    onSilentClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRoundness: Float = 1f
) {
    val colors = ExpressiveTheme.colors
    val normalEnabled = true
    val downgradeEnabled = isShizukuConnected
    val silentEnabled = isShizukuConnected
    val showFooter = !isShizukuConnected

    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .width(292.dp)
            .clip(shape)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
    ) {
        Text(
            text = stringResource(R.string.apk_install_method_header, selectedCount),
            fontFamily = LocalAppFont.current,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            color = colors.muted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
        HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha * 0.7f), thickness = 1.dp)

        InstallRow(
            cornerRoundness = cornerRoundness,
            icon = Icons.Default.ArrowDownward,
            title = stringResource(R.string.apk_normal_install),
            subtitle = stringResource(R.string.apk_normal_install_sub),
            enabled = normalEnabled,
            onClick = onNormalClick,
            trailingContent = { BatchCountPill(normalPillText, normalPillIsCoral, !normalEnabled, cornerRoundness) }
        )
        HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha * 0.7f), thickness = 1.dp)
        InstallRow(
            cornerRoundness = cornerRoundness,
            icon = Icons.Default.KeyboardDoubleArrowDown,
            title = stringResource(R.string.apk_downgrade),
            subtitle = stringResource(R.string.apk_downgrade_sub),
            enabled = downgradeEnabled,
            onClick = onDowngradeClick,
            trailingContent = { BatchCountPill(downgradePillText, downgradePillIsCoral, !downgradeEnabled, cornerRoundness) }
        )
        HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha * 0.7f), thickness = 1.dp)
        InstallRow(
            cornerRoundness = cornerRoundness,
            icon = Icons.Default.Bolt,
            title = stringResource(R.string.apk_silent_install),
            subtitle = stringResource(R.string.apk_silent_install_sub),
            enabled = silentEnabled,
            onClick = onSilentClick,
            trailingContent = { BatchCountPill(silentPillText, silentPillIsCoral, !silentEnabled, cornerRoundness) }
        )

        if (showFooter) {
            HorizontalDivider(color = colors.line.copy(alpha = colors.lineAlpha * 0.7f), thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.size(8.dp).background(ExpressiveColors.OrionRose, CircleShape))
                Text(
                    text = stringResource(R.string.apk_shizuku_not_connected),
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    color = ExpressiveColors.OrionRose
                )
            }
        }
    }
}

enum class InstallMode { NORMAL, DOWNGRADE, SILENT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchInstallSheet(
    fileCount: Int,
    selectedMode: InstallMode,
    apks: List<BatchApkItem>,
    isShizukuConnected: Boolean,
    onRemove: (BatchApkItem) -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRoundness: Float = 1f
) {
    val colors = ExpressiveTheme.colors
    val modeName = when (selectedMode) {
        InstallMode.NORMAL -> "Normal"
        InstallMode.DOWNGRADE -> "Downgrade"
        InstallMode.SILENT -> "Silent"
    }

    ModalBottomSheet(
        onDismissRequest = onCancel,
        modifier = modifier,
        dragHandle = null,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.container)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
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
                title = stringResource(R.string.apk_mode_install, modeName),
                subtitle = stringResource(R.string.apk_packages_queued, fileCount),
                icon = Icons.Default.Android,
                accent = ExpressiveColors.OrionAmber
            )

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 320.dp)
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                itemsIndexed(apks) { index, apk ->
                    BatchApkRow(
                        apk = apk,
                        index = index,
                        totalCount = apks.size,
                        onRemove = { onRemove(apk) },
                        cornerRoundness = cornerRoundness
                    )
                }
            }

            if (isShizukuConnected) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).background(ExpressiveColors.OrionGreen, CircleShape))
                    Text(
                        text = stringResource(R.string.apk_shizuku_connected),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = ExpressiveColors.OrionGreen
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.card, contentColor = colors.text),
                    border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha))
                ) {
                    Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, fontWeight = FontWeight.Medium)
                }
                Button(
                    onClick = onInstall,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                ) {
                    Text(stringResource(R.string.apk_install_n, fileCount), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun BatchApkRow(
    apk: BatchApkItem,
    onRemove: () -> Unit,
    cornerRoundness: Float,
    index: Int = 0,
    totalCount: Int = 1
) {
    val colors = ExpressiveTheme.colors
    val shape = orionSegmentedShape(index, totalCount, outerRadius = 18.dp, innerRadius = 6.dp)
    val (badgeBg, badgeFg) = orionTonal(ExpressiveColors.OrionAmber)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(OrionShapes.Cookie6Shape)
                .background(badgeBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = apk.initial,
                fontFamily = LocalAppFont.current,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = badgeFg
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = apk.name,
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = apk.versionTransition,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted
            )
            if (apk.note != null) {
                Spacer(modifier = Modifier.height(4.dp))
                val (noteBg, noteFg) = orionTonal(if (apk.isNoteWarning) ExpressiveColors.OrionRose else ExpressiveColors.OrionGreen)
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(noteBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = apk.note,
                        fontFamily = LocalAppFont.current,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = noteFg
                    )
                }
            }
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_remove), tint = colors.muted, modifier = Modifier.size(16.dp))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF191517)
@Composable
fun ApkInstallPopupPreviews() {
    SiftTheme(darkTheme = true) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            val modes1 = evaluateInstallModes(
                selectedApk = ApkVersionInfo("com.teslacoilsw.launcher", 810, "8.1"),
                installedApp = ApkVersionInfo("com.teslacoilsw.launcher", 820, "8.2"),
                shizukuConnected = true
            )
            SingleApkInstallPopup("Nova Launcher", "8.2 -> 8.1", modes1, {}, {}, {}, cornerRoundness = 1.0f)
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF191517)
@Composable
fun BatchInstallPreviews() {
    SiftTheme(darkTheme = true) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BatchApkInstallPopup(
                selectedCount = 2,
                normalPillText = "2 apps",
                normalPillIsCoral = false,
                downgradePillText = "0 apps",
                downgradePillIsCoral = true,
                silentPillText = "2 apps",
                silentPillIsCoral = false,
                isShizukuConnected = false,
                onNormalClick = {},
                onDowngradeClick = {},
                onSilentClick = {},
                cornerRoundness = 1.0f
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF191517)
@Composable
fun BatchInstallSheetPreview1() {
    SiftTheme(darkTheme = true) {
        val apks = listOf(
            BatchApkItem("Nova Launcher", "N", "v1.0 -> v1.1"),
            BatchApkItem("Spotify", "S", "Not currently installed")
        )
        BatchInstallSheet(
            fileCount = 2,
            selectedMode = InstallMode.NORMAL,
            apks = apks,
            isShizukuConnected = true,
            onRemove = {},
            onCancel = {},
            onInstall = {},
            cornerRoundness = 1.0f
        )
    }
}
