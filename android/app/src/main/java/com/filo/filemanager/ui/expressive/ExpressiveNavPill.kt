package com.filo.filemanager.ui.expressive

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.R
import com.filo.filemanager.ui.theme.LocalAppFont

enum class ExpressiveTab(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    BROWSE("browse", "Browse", Icons.Outlined.Folder, Icons.Filled.Folder),
    SEND("send", "Send", Icons.AutoMirrored.Outlined.Send, Icons.AutoMirrored.Filled.Send)
}

/**
 * Orion-styled Floating Navigation Pill with scalloped Cookie "+" FAB.
 * Morphs cleanly into the single-window [ExpressiveSelectionBar] when selecting items.
 */
@Composable
fun ExpressiveNavShell(
    activeTab: ExpressiveTab,
    onTabSelected: (ExpressiveTab) -> Unit,
    onFabClick: () -> Unit,
    isSelectionMode: Boolean,
    selectedCount: Int,
    onClearSelection: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectAll: (() -> Unit)? = null,
    onSelectNone: (() -> Unit)? = null,
    onBatchRename: (() -> Unit)? = null,
    isFabExpanded: Boolean = false,
    onMoveToVault: (() -> Unit)? = null
) {
    if (isSelectionMode) {
        ExpressiveSelectionBar(
            selectedCount = selectedCount,
            onClearSelection = onClearSelection,
            onSelectAll = onSelectAll ?: {},
            onSelectNone = onSelectNone ?: {},
            onBatchRename = onBatchRename ?: {},
            onShare = onShare,
            onCopy = onCopy,
            onCut = onMove,
            onDelete = onDelete,
            modifier = modifier,
            onMoveToVault = onMoveToVault
        )
    } else {
        val colors = ExpressiveTheme.colors
        val reduced = LocalReducedMotion.current

        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                // Floating Orion capsule dock
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                        .shadow(
                            elevation = 12.dp,
                            shape = CircleShape,
                            ambientColor = Color.Transparent,
                            spotColor = colors.shadow.copy(alpha = 0.28f)
                        )
                        .clip(CircleShape)
                        .background(colors.container)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 1.2f), CircleShape)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ExpressiveTab.entries.forEach { tab ->
                        val isActive = tab == activeTab
                        ExpressiveNavTabItem(
                            tab = tab,
                            isActive = isActive,
                            onClick = {
                                com.filo.filemanager.ui.TabSwitchLatencyTracker.onTabTap(tab.name)
                                onTabSelected(tab)
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Scalloped Cookie "+" FAB paired with the dock
                val fabShape = rememberIconShape(lobes = 10, amplitude = 0.08f)
                val fabInteractionSource = remember { MutableInteractionSource() }
                val fabRotationState = animateFloatAsState(
                    targetValue = if (isFabExpanded) 45f else 0f,
                    animationSpec = if (reduced) snap() else ExpressiveMotion.SpringSpec,
                    label = "fab_rotation"
                )

                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .pressScale(pressedScale = 0.93f, interactionSource = fabInteractionSource)
                        .shadow(
                            elevation = 10.dp,
                            shape = CircleShape,
                            ambientColor = Color.Transparent,
                            spotColor = colors.shadow.copy(alpha = 0.28f)
                        )
                        .clip(fabShape)
                        .background(colors.accent)
                        .clickable(
                            interactionSource = fabInteractionSource,
                            indication = null,
                            onClick = onFabClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = if (isFabExpanded) stringResource(R.string.close) else stringResource(R.string.create_action),
                        tint = colors.ink,
                        modifier = Modifier
                            .size(25.dp)
                            .graphicsLayer { rotationZ = fabRotationState.value }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpressiveNavTabItem(
    tab: ExpressiveTab,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val showLabels = LocalShowNavLabels.current
    val interactionSource = remember { MutableInteractionSource() }

    val tabBgColorState = animateColorAsState(
        targetValue = if (isActive) colors.insetCard else Color.Transparent,
        animationSpec = if (reduced) snap() else ExpressiveMotion.ColorTween,
        label = "tab_bg_color"
    )

    val iconTint by animateColorAsState(
        targetValue = if (isActive) colors.text else colors.muted,
        animationSpec = if (reduced) snap() else ExpressiveMotion.ColorTween,
        label = "tab_icon_tint"
    )

    val tabLabel = when (tab) {
        ExpressiveTab.HOME -> stringResource(R.string.nav_home)
        ExpressiveTab.BROWSE -> stringResource(R.string.nav_browse)
        ExpressiveTab.SEND -> stringResource(R.string.nav_send)
    }

    val tabPadding by animateDpAsState(
        targetValue = if (isActive && showLabels) 14.dp else 16.dp,
        animationSpec = if (reduced) snap() else ExpressiveMotion.FastDpTween,
        label = "tab_h_padding"
    )

    Box(
        modifier = Modifier
            .height(46.dp)
            .clip(CircleShape)
            .drawBehind { drawRect(tabBgColorState.value) }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = tabPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isActive) tab.selectedIcon else tab.icon,
                contentDescription = tabLabel,
                tint = iconTint,
                modifier = Modifier.size(21.dp)
            )
            AnimatedVisibility(
                visible = isActive && showLabels,
                enter = if (reduced) fadeIn(snap()) else (
                    fadeIn(animationSpec = tween(210, easing = ExpressiveMotion.SmoothEasing)) +
                    expandHorizontally(
                        animationSpec = tween(220, easing = ExpressiveMotion.EmphasizedEasing),
                        expandFrom = Alignment.Start
                    )
                ),
                exit = if (reduced) fadeOut(snap()) else (
                    fadeOut(animationSpec = tween(185, easing = ExpressiveMotion.EmphasizedEasing)) +
                    shrinkHorizontally(
                        animationSpec = tween(210, easing = ExpressiveMotion.EmphasizedEasing),
                        shrinkTowards = Alignment.Start
                    )
                )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tabLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = LocalAppFont.current,
                        color = colors.text,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
