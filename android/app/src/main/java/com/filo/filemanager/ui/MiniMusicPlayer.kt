package com.filo.filemanager.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.R
import com.filo.filemanager.cast.FiloCastButton
import com.filo.filemanager.cast.FiloCastManager
import com.filo.filemanager.cast.FiloCastStatusBanner
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.expressive.ExpressiveMotion
import com.filo.filemanager.ui.expressive.ExpressiveSlider
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.LocalReducedMotion
import com.filo.filemanager.ui.expressive.OrionShapes
import com.filo.filemanager.ui.expressive.OrionTonalIcon
import com.filo.filemanager.ui.expressive.orionSpringClick
import com.filo.filemanager.ui.expressive.orionTonal
import com.filo.filemanager.ui.theme.LocalAppFont
import java.util.Locale

/** Playback position, provided from MainActivity so only the players redraw on each tick. */
val LocalAudioPosition = staticCompositionLocalOf<kotlinx.coroutines.flow.StateFlow<Long>> {
    kotlinx.coroutines.flow.MutableStateFlow(0L)
}

@Composable
fun MiniMusicPlayer(
    state: AppState,
    onAction: (AppAction) -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.currentAudioFile == null) return
    val audioPosition by LocalAudioPosition.current.collectAsState()
    val context = LocalContext.current
    val castState by FiloCastManager.castState.collectAsState()

    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val reduced = LocalReducedMotion.current
    val audioAccent = ExpressiveTokens.categorySemantic("audio")
    val (audioBg, audioFg) = orionTonal(audioAccent)

    var isExpanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = if (reduced) snap() else tween(220, easing = ExpressiveMotion.EmphasizedEasing),
        label = "mini_player_chevron"
    )

    val progressFraction = if (state.audioDuration > 0) {
        (audioPosition.toFloat() / state.audioDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction,
        animationSpec = if (reduced) snap() else tween(150),
        label = "mini_player_progress"
    )

    val artworkBitmap = remember(state.audioArtworkData) {
        state.audioArtworkData?.let { bytes ->
            try {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) {
                null
            }
        }
    }

    val sheetShape = RoundedCornerShape(26.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 10.dp,
                shape = sheetShape,
                ambientColor = Color.Transparent,
                spotColor = colors.shadow.copy(alpha = 0.28f)
            )
            .clip(sheetShape)
            .background(colors.container)
            .border(
                width = 1.dp,
                color = colors.line.copy(alpha = colors.lineAlpha),
                shape = sheetShape
            )
    ) {
        // Centered Orion Grab Handle
        Box(
            modifier = Modifier
                .padding(top = 8.dp, bottom = 4.dp)
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.muted.copy(alpha = 0.35f))
                .align(Alignment.CenterHorizontally)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    haptics.tap()
                    isExpanded = !isExpanded
                }
        )

        // Collapsed Main Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 10.dp, top = 2.dp, bottom = if (isExpanded) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        haptics.tap()
                        isExpanded = !isExpanded
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (artworkBitmap != null) {
                        AsyncImage(
                            model = artworkBitmap,
                            contentDescription = stringResource(R.string.album_art),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(14.dp))
                        )
                    } else {
                        OrionTonalIcon(
                            icon = Icons.Outlined.MusicNote,
                            accent = audioAccent,
                            size = 44.dp,
                            shape = OrionShapes.Cookie9Shape
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.audioTitle.ifEmpty { stringResource(R.string.now_playing) },
                        fontFamily = LocalAppFont.current,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val artistText = if (castState.isConnected) {
                        "Casting to ${castState.deviceName ?: "TV"}"
                    } else {
                        state.audioArtist.ifEmpty { "Unknown Artist" }
                    }
                    val timeText = if (state.audioDuration > 0) {
                        " · ${formatTime(audioPosition)} / ${formatTime(state.audioDuration)}"
                    } else ""
                    Text(
                        text = "$artistText$timeText",
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        color = if (castState.isConnected) colors.accent else colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Playback controls: Prev, Play/Pause, Next, Chevron, Stop
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = {
                        haptics.tap()
                        onAction(AppAction.PlayPreviousAudio)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = stringResource(R.string.previous_track),
                        tint = colors.muted,
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Accent Play/Pause Pill Button
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .orionSpringClick(CircleShape, pressedScale = 0.92f) {
                            haptics.tap()
                            onAction(AppAction.ToggleAudioPlayback)
                        }
                        .background(colors.accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (state.isAudioPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isAudioPlaying) stringResource(R.string.pause) else stringResource(R.string.play),
                        tint = colors.ink,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = {
                        haptics.tap()
                        onAction(AppAction.PlayNextAudio)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = stringResource(R.string.next_track),
                        tint = colors.muted,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = {
                        haptics.tap()
                        isExpanded = !isExpanded
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = colors.muted,
                        modifier = Modifier
                            .size(19.dp)
                            .rotate(chevronRotation)
                    )
                }

                IconButton(
                    onClick = {
                        haptics.tap()
                        onAction(AppAction.StopAudio)
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = colors.muted.copy(alpha = 0.65f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Integrated Slim Progress Line (visible in collapsed state)
        AnimatedVisibility(
            visible = !isExpanded,
            enter = if (reduced) fadeIn(snap()) else (
                expandVertically(tween(200, easing = ExpressiveMotion.EmphasizedEasing)) +
                    fadeIn(tween(180, easing = ExpressiveMotion.SmoothEasing))
            ),
            exit = if (reduced) fadeOut(snap()) else (
                shrinkVertically(tween(180, easing = ExpressiveMotion.EmphasizedEasing)) +
                    fadeOut(tween(150, easing = ExpressiveMotion.EmphasizedEasing))
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(colors.line.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .fillMaxHeight()
                        .background(colors.accent)
                )
            }
        }

        // Expanded Action Sheet Content
        AnimatedVisibility(
            visible = isExpanded,
            enter = if (reduced) fadeIn(snap()) else (
                expandVertically(ExpressiveMotion.ExpandSizeTween) +
                    fadeIn(ExpressiveMotion.ExpandFadeIn)
            ),
            exit = if (reduced) fadeOut(snap()) else (
                shrinkVertically(ExpressiveMotion.ExpandSizeTween) +
                    fadeOut(ExpressiveMotion.CollapseFadeOut)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp)
            ) {
                HorizontalDivider(
                    color = colors.line.copy(alpha = colors.lineAlpha),
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                var isSeeking by remember { mutableStateOf(false) }
                var seekPos by remember { mutableFloatStateOf(0f) }

                ExpressiveSlider(
                    value = if (isSeeking) seekPos else audioPosition.toFloat(),
                    onValueChange = {
                        isSeeking = true
                        seekPos = it
                    },
                    onValueChangeFinished = {
                        isSeeking = false
                        onAction(AppAction.SeekAudio(seekPos.toLong()))
                    },
                    valueRange = 0f..(state.audioDuration.takeIf { it > 0 }?.toFloat() ?: 100f),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(if (isSeeking) seekPos.toLong() else audioPosition),
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        color = colors.muted,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = formatTime(state.audioDuration),
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        color = colors.muted,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Quick Action Pills Row (-10s, +10s, Full Player)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .orionSpringClick(CircleShape) {
                                haptics.tap()
                                val target = (audioPosition - 10000L).coerceAtLeast(0L)
                                onAction(AppAction.SeekAudio(target))
                            }
                            .background(colors.card, CircleShape)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = null,
                            tint = colors.text,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "-10s",
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text
                        )
                    }

                    Row(
                        modifier = Modifier
                            .orionSpringClick(CircleShape) {
                                haptics.tap()
                                val target = (audioPosition + 10000L).coerceAtMost(state.audioDuration)
                                onAction(AppAction.SeekAudio(target))
                            }
                            .background(colors.card, CircleShape)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.FastForward,
                            contentDescription = null,
                            tint = colors.text,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "+10s",
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    FiloCastButton(
                        tint = colors.text,
                        onUnavailableClick = { msg -> onAction(AppAction.ShowToast(msg)) },
                        modifier = Modifier.size(34.dp)
                    )

                    Row(
                        modifier = Modifier
                            .orionSpringClick(CircleShape) {
                                haptics.tap()
                                onAction(AppAction.SetShowFullScreenPlayer(true))
                            }
                            .background(audioBg, CircleShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInFull,
                            contentDescription = null,
                            tint = audioFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.music_full_player),
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = audioFg
                        )
                    }
                }

                FiloCastStatusBanner(
                    castState = castState,
                    onStopCasting = { FiloCastManager.stopCasting(context) },
                    onDismissError = { FiloCastManager.clearError() },
                    darkOverlay = false,
                    modifier = Modifier.padding(top = 8.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

private fun formatTime(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
