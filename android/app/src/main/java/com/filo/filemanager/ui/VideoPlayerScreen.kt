package com.filo.filemanager.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.cast.CastPlayer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.cast.CastMediaHttpServer
import com.filo.filemanager.cast.CastMediaKind
import com.filo.filemanager.cast.FiloCastButton
import com.filo.filemanager.cast.FiloCastManager
import com.filo.filemanager.cast.FiloCastStatusBanner
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.expressive.ExpressiveConfirmationSheet
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.orionSpringClick
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private enum class VideoResizeOption(val label: String, val scale: ContentScale) {
    FIT("Fit", ContentScale.Fit),
    FILL("Zoom", ContentScale.Crop),
    STRETCH("Stretch", ContentScale.FillBounds)
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    files: List<FileItem>,
    initialIndex: Int,
    onClose: () -> Unit,
    onDeleteClick: (FileItem) -> Unit,
    onShowToast: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHaptics.current
    val colors = ExpressiveTheme.colors

    var currentIndex by remember(files, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, (files.size - 1).coerceAtLeast(0)))
    }
    val currentFile = files.getOrNull(currentIndex)

    LaunchedEffect(files) {
        if (files.isEmpty()) onClose()
    }
    if (currentFile == null) return

    var showControls by remember { mutableStateOf(true) }
    var isControlsLocked by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    var isMuted by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var backgroundAudioEnabled by remember { mutableStateOf(false) }
    var selectedSubtitleUri by remember(currentFile.path) { mutableStateOf<Uri?>(null) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var resizeOption by remember { mutableStateOf(VideoResizeOption.FIT) }
    var isLandscape by remember { mutableStateOf(false) }

    val subtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedSubtitleUri = uri
            onShowToast("Subtitle loaded")
        }
    }

    // Seek flash badge ("-10s" or "+10s")
    var seekBadgeText by remember { mutableStateOf<String?>(null) }
    var seekBadgeTick by remember { mutableIntStateOf(0) }

    val activity = remember(context) { context.findHostActivity() }
    val initialOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = initialOrientation
        }
    }

    LaunchedEffect(isLandscape, activity) {
        if (activity != null) {
            activity.requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                initialOrientation
            }
        }
    }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()
            setAudioAttributes(attrs, true)
            setHandleAudioBecomingNoisy(true)
        }
    }

    val castPlayer = remember(context, exoPlayer) {
        FiloCastManager.buildCastPlayer(context, exoPlayer)
    }
    val activePlayer: Player = castPlayer ?: exoPlayer
    val castState by FiloCastManager.castState.collectAsState()
    var deviceInfo by remember(activePlayer) { mutableStateOf(activePlayer.deviceInfo) }
    val isCastSessionAvailable = deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE || castState.isConnected

    LaunchedEffect(context) {
        withContext(Dispatchers.IO) {
            CastMediaHttpServer.ensureStarted(context)
        }
    }

    LaunchedEffect(castState.errorMessage) {
        val msg = castState.errorMessage
        if (!msg.isNullOrBlank()) {
            onShowToast(msg)
        }
    }

    DisposableEffect(activePlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = activePlayer.duration.coerceAtLeast(0L)
                    playerError = null
                } else if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    showControls = true
                }
            }

            override fun onDeviceInfoChanged(info: DeviceInfo) {
                deviceInfo = info
                if (info.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE) {
                    FiloCastManager.updateActiveMedia(CastMediaKind.VIDEO, currentFile.name)
                } else {
                    FiloCastManager.updateActiveMedia(CastMediaKind.NONE, null)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = error.localizedMessage ?: "Unable to play this video"
                showControls = true
            }
        }
        activePlayer.addListener(listener)

        onDispose {
            activePlayer.removeListener(listener)
            activePlayer.release()
        }
    }

    // Pause local video if activity goes to background unless casting or background audio enabled
    DisposableEffect(lifecycleOwner, activePlayer, isCastSessionAvailable, backgroundAudioEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && !isCastSessionAvailable && !backgroundAudioEnabled) {
                activePlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Load current video (with optional external or sibling .srt/.vtt subtitle track) into CastPlayer / ExoPlayer
    LaunchedEffect(currentFile.path, selectedSubtitleUri) {
        val resumePos = if (selectedSubtitleUri != null && positionMs > 0L) positionMs else 0L
        playerError = null
        isBuffering = true
        if (resumePos == 0L) {
            durationMs = 0L
            positionMs = 0L
            bufferedMs = 0L
        }
        val mediaItem = withContext(Dispatchers.IO) {
            val baseItem = FiloCastManager.buildCastAwareMediaItem(
                context = context,
                path = currentFile.path,
                title = currentFile.name,
                isRemoteActive = isCastSessionAvailable
            )
            if (isCastSessionAvailable) return@withContext baseItem

            // Resolve picked subtitle or auto-detect sibling .srt / .vtt next to the video
            val subUri = selectedSubtitleUri ?: run {
                val vid = File(currentFile.path)
                val parent = vid.parentFile
                val baseName = vid.nameWithoutExtension
                if (parent != null) {
                    listOf("srt", "vtt")
                        .map { File(parent, "$baseName.$it") }
                        .firstOrNull { it.exists() && it.isFile }
                        ?.let { Uri.fromFile(it) }
                } else null
            }

            if (subUri != null) {
                val subPath = subUri.toString().lowercase()
                val mime = if (subPath.endsWith(".vtt")) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
                val subConfig = MediaItem.SubtitleConfiguration.Builder(subUri)
                    .setMimeType(mime)
                    .setLanguage("en")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
                baseItem.buildUpon()
                    .setSubtitleConfigurations(listOf(subConfig))
                    .build()
            } else {
                baseItem
            }
        }
        if (isCastSessionAvailable) {
            FiloCastManager.updateActiveMedia(CastMediaKind.VIDEO, currentFile.name)
        }
        activePlayer.setMediaItem(mediaItem)
        activePlayer.prepare()
        if (resumePos > 0L) activePlayer.seekTo(resumePos)
        activePlayer.playWhenReady = true
    }

    LaunchedEffect(playbackSpeed, isCastSessionAvailable) {
        if (!isCastSessionAvailable) {
            activePlayer.setPlaybackSpeed(playbackSpeed)
        }
    }

    LaunchedEffect(isMuted) {
        activePlayer.volume = if (isMuted) 0f else 1f
    }

    // Smooth playback position polling while playing
    LaunchedEffect(activePlayer, isPlaying, isScrubbing) {
        while (true) {
            if (!isScrubbing) {
                positionMs = activePlayer.currentPosition.coerceAtLeast(0L)
                bufferedMs = activePlayer.bufferedPosition.coerceAtLeast(0L)
                val dur = activePlayer.duration
                if (dur > 0L) durationMs = dur
            }
            delay(if (isPlaying) 250L else 500L)
        }
    }

    // Auto-hide controls after 3.5 seconds while playing locally
    LaunchedEffect(showControls, isPlaying, isScrubbing, showSpeedMenu, showMoreMenu, isControlsLocked, isCastSessionAvailable) {
        if (showControls && isPlaying && !isScrubbing && !showSpeedMenu && !showMoreMenu && !isControlsLocked && !isCastSessionAvailable) {
            delay(3500L)
            showControls = false
        }
    }

    LaunchedEffect(seekBadgeTick) {
        if (seekBadgeTick > 0) {
            delay(750L)
            seekBadgeText = null
        }
    }

    BackHandler {
        when {
            showDeleteConfirm -> showDeleteConfirm = false
            showMoreMenu -> showMoreMenu = false
            showSpeedMenu -> showSpeedMenu = false
            isControlsLocked -> {
                isControlsLocked = false
                showControls = true
            }
            isLandscape -> isLandscape = false
            else -> onClose()
        }
    }

    if (showDeleteConfirm) {
        ExpressiveConfirmationSheet(
            title = stringResource(R.string.video_delete_title, currentFile.name),
            subtitle = stringResource(R.string.delete_warning_undone),
            confirmLabel = stringResource(R.string.delete_action),
            cancelLabel = stringResource(R.string.cancel),
            onConfirm = {
                haptics.delete()
                showDeleteConfirm = false
                activePlayer.pause()
                onDeleteClick(currentFile)
            },
            onDismissRequest = {
                haptics.tap()
                showDeleteConfirm = false
            }
        )
    }

    val displayedPosition = if (isScrubbing) scrubPositionMs else positionMs
    val isRemotePlayback = isCastSessionAvailable || deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Video surface keyed on deviceInfo so surface rebinds cleanly on Cast switch
        key(deviceInfo, isRemotePlayback) {
            if (isRemotePlayback) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0E0F14)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CastConnected,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = "Casting to ${castState.deviceName ?: "TV"}",
                            fontFamily = LocalAppFont.current,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            text = currentFile.name,
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                ContentFrame(
                    player = activePlayer,
                    surfaceType = SURFACE_TYPE_SURFACE_VIEW,
                    contentScale = resizeOption.scale,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Gesture layer (tap to toggle controls, double tap left/center/right to seek or play/pause)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isControlsLocked, durationMs) {
                    detectTapGestures(
                        onTap = {
                            if (isControlsLocked) {
                                showControls = !showControls
                            } else {
                                showControls = !showControls
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            if (isControlsLocked) return@detectTapGestures
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            val frac = tapOffset.x / width
                            when {
                                frac < 0.35f -> {
                                    val target = (activePlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    activePlayer.seekTo(target)
                                    positionMs = target
                                    seekBadgeText = "-10s"
                                    seekBadgeTick++
                                    haptics.tap()
                                }
                                frac > 0.65f -> {
                                    val maxDur = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                    val target = (activePlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                    activePlayer.seekTo(target)
                                    positionMs = target
                                    seekBadgeText = "+10s"
                                    seekBadgeTick++
                                    haptics.tap()
                                }
                                else -> {
                                    if (activePlayer.isPlaying) activePlayer.pause() else activePlayer.play()
                                    haptics.tap()
                                }
                            }
                        }
                    )
                }
        )

        // Buffering / error center overlay
        if (playerError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF141418).copy(alpha = 0.92f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = ExpressiveTokens.OrionRose,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.video_cant_play),
                    fontFamily = LocalAppFont.current,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = playerError ?: "",
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.5.sp,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        openVideoExternally(context, currentFile)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.ink
                    )
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.video_open_other_app), fontFamily = LocalAppFont.current, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        } else if (isBuffering && !showControls) {
            CircularProgressIndicator(
                color = colors.accent,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(42.dp)
            )
        }

        // Seek feedback pill ("-10s" / "+10s")
        AnimatedVisibility(
            visible = seekBadgeText != null,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(
                    if (seekBadgeText == "-10s") Alignment.CenterStart else Alignment.CenterEnd
                )
                .padding(horizontal = 42.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.68f),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (seekBadgeText == "-10s") Icons.Default.Replay10 else Icons.Default.Forward10,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = seekBadgeText ?: "",
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        // Locked state minimal unlock button
        AnimatedVisibility(
            visible = isControlsLocked && showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF141418).copy(alpha = 0.84f),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        haptics.tap()
                        isControlsLocked = false
                        showControls = true
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.LockOpen, contentDescription = stringResource(R.string.unlock_action), tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.video_tap_to_unlock), fontFamily = LocalAppFont.current, fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Full unlocked controls overlay
        AnimatedVisibility(
            visible = showControls && !isControlsLocked && playerError == null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top gradient + Top bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .orionSpringClick(CircleShape) {
                                    haptics.tap()
                                    onClose()
                                }
                                .background(Color.White.copy(alpha = 0.14f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentFile.name,
                                fontFamily = LocalAppFont.current,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitleText = buildString {
                                if (files.size > 1) append("${currentIndex + 1} of ${files.size} · ")
                                append(formatSize(File(currentFile.path).length().takeIf { it > 0L } ?: currentFile.sizeBytes))
                            }
                            Text(
                                text = subtitleText,
                                fontFamily = LocalAppFont.current,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .orionSpringClick(CircleShape) {
                                    haptics.tap()
                                    subtitlePicker.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*"))
                                }
                                .background(
                                    if (selectedSubtitleUri != null) Color(0xFF3B82F6).copy(alpha = 0.5f)
                                    else Color.White.copy(alpha = 0.14f),
                                    CircleShape
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Subtitles,
                                contentDescription = "Load subtitles (.srt / .vtt)",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .orionSpringClick(CircleShape) {
                                    haptics.tap()
                                    backgroundAudioEnabled = !backgroundAudioEnabled
                                    onShowToast(
                                        if (backgroundAudioEnabled) "Background audio enabled"
                                        else "Background audio disabled"
                                    )
                                }
                                .background(
                                    if (backgroundAudioEnabled) Color(0xFF10B981).copy(alpha = 0.55f)
                                    else Color.White.copy(alpha = 0.14f),
                                    CircleShape
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Headphones,
                                contentDescription = "Background audio",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color.White.copy(alpha = 0.14f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            FiloCastButton(
                                tint = Color.White,
                                onUnavailableClick = onShowToast,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .orionSpringClick(CircleShape) {
                                    haptics.tap()
                                    isControlsLocked = true
                                    showControls = false
                                }
                                .background(Color.White.copy(alpha = 0.14f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(R.string.video_lock_controls),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .orionSpringClick(CircleShape) {
                                        haptics.tap()
                                        showMoreMenu = true
                                    }
                                    .background(Color.White.copy(alpha = 0.14f), CircleShape)
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.more_options),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                containerColor = Color(0xFF1C1C22),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Outlined.Share, null, tint = Color.White) },
                                    text = { Text(stringResource(R.string.share), fontFamily = LocalAppFont.current, color = Color.White) },
                                    onClick = {
                                        showMoreMenu = false
                                        shareVideoFile(context, currentFile)
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = Color.White) },
                                    text = { Text(stringResource(R.string.video_open_external), fontFamily = LocalAppFont.current, color = Color.White) },
                                    onClick = {
                                        showMoreMenu = false
                                        activePlayer.pause()
                                        openVideoExternally(context, currentFile)
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = ExpressiveTokens.OrionRose) },
                                    text = { Text(stringResource(R.string.delete_label), fontFamily = LocalAppFont.current, color = ExpressiveTokens.OrionRose) },
                                    onClick = {
                                        showMoreMenu = false
                                        showDeleteConfirm = true
                                    }
                                )
                            }
                        }
                    }

                    FiloCastStatusBanner(
                        castState = castState,
                        onStopCasting = { FiloCastManager.stopCasting(context) },
                        onDismissError = { FiloCastManager.clearError() },
                        darkOverlay = true,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                // Center playback controls (Prev / -10s / Play-Pause / +10s / Next)
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (files.size > 1) {
                        val hasPrev = currentIndex > 0
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable(enabled = hasPrev) {
                                    haptics.tap()
                                    currentIndex--
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = stringResource(R.string.previous_track),
                                tint = Color.White.copy(alpha = if (hasPrev) 1f else 0.35f),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.48f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable {
                                haptics.tap()
                                val target = (activePlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                activePlayer.seekTo(target)
                                positionMs = target
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay10,
                            contentDescription = stringResource(R.string.video_rewind_10s),
                            tint = Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .orionSpringClick(CircleShape, pressedScale = 0.92f) {
                                haptics.tap()
                                if (activePlayer.playbackState == Player.STATE_ENDED) {
                                    activePlayer.seekTo(0L)
                                    activePlayer.play()
                                } else if (activePlayer.isPlaying) {
                                    activePlayer.pause()
                                } else {
                                    activePlayer.play()
                                }
                            }
                            .background(colors.accent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = colors.ink,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = colors.ink,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.48f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable {
                                haptics.tap()
                                val maxDur = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                val target = (activePlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                activePlayer.seekTo(target)
                                positionMs = target
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward10,
                            contentDescription = stringResource(R.string.video_forward_10s),
                            tint = Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }

                    if (files.size > 1) {
                        val hasNext = currentIndex < files.lastIndex
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable(enabled = hasNext) {
                                    haptics.tap()
                                    currentIndex++
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = stringResource(R.string.next_track),
                                tint = Color.White.copy(alpha = if (hasNext) 1f else 0.35f),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }

                // Bottom gradient + Scrubber + Quick utility bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    // Time labels + Scrubber
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatVideoDuration(displayedPosition),
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White
                        )
                        Text(
                            text = formatVideoDuration(durationMs),
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }

                    val safeDuration = durationMs.coerceAtLeast(1L).toFloat()
                    Slider(
                        value = displayedPosition.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
                        onValueChange = { newVal ->
                            isScrubbing = true
                            scrubPositionMs = newVal.toLong()
                        },
                        onValueChangeFinished = {
                            activePlayer.seekTo(scrubPositionMs)
                            positionMs = scrubPositionMs
                            isScrubbing = false
                        },
                        valueRange = 0f..safeDuration,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Bottom utility pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Speed picker
                        Box {
                            VideoControlPill(
                                icon = Icons.Outlined.Speed,
                                label = if (playbackSpeed == 1.0f) "1x" else "${playbackSpeed}x",
                                highlighted = playbackSpeed != 1.0f,
                                accent = colors.accent,
                                ink = colors.ink,
                                onClick = { showSpeedMenu = true }
                            )
                            DropdownMenu(
                                expanded = showSpeedMenu,
                                onDismissRequest = { showSpeedMenu = false },
                                containerColor = Color(0xFF1C1C22),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                    val selected = playbackSpeed == spd
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${spd}x",
                                                fontFamily = LocalAppFont.current,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (selected) colors.accent else Color.White
                                            )
                                        },
                                        trailingIcon = {
                                            if (selected) {
                                                Icon(Icons.Default.Check, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                            }
                                        },
                                        onClick = {
                                            playbackSpeed = spd
                                            showSpeedMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoControlPill(
                                icon = if (isMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                                label = if (isMuted) "Muted" else "Sound",
                                highlighted = isMuted,
                                accent = colors.accent,
                                ink = colors.ink,
                                onClick = {
                                    haptics.tap()
                                    isMuted = !isMuted
                                }
                            )

                            VideoControlPill(
                                icon = Icons.Outlined.AspectRatio,
                                label = resizeOption.label,
                                highlighted = resizeOption != VideoResizeOption.FIT,
                                accent = colors.accent,
                                ink = colors.ink,
                                onClick = {
                                    haptics.tap()
                                    val all = VideoResizeOption.entries
                                    resizeOption = all[(resizeOption.ordinal + 1) % all.size]
                                }
                            )

                            VideoControlPill(
                                icon = if (isLandscape) Icons.Outlined.ScreenLockPortrait else Icons.Outlined.ScreenRotation,
                                label = if (isLandscape) "Portrait" else "Rotate",
                                highlighted = isLandscape,
                                accent = colors.accent,
                                ink = colors.ink,
                                onClick = {
                                    haptics.tap()
                                    isLandscape = !isLandscape
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoControlPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean,
    accent: Color,
    ink: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (highlighted) accent else Color.White.copy(alpha = 0.14f),
        border = if (highlighted) null else androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) ink else Color.White,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlighted) ink else Color.White
            )
        }
    }
}

private fun formatVideoDuration(ms: Long): String {
    val totalSecs = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSecs / 3600L
    val mins = (totalSecs % 3600L) / 60L
    val secs = totalSecs % 60L
    return if (hrs > 0L) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

private fun shareVideoFile(context: Context, file: FileItem) {
    try {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(file.path)
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Video"))
    } catch (_: Exception) {}
}

private fun openVideoExternally(context: Context, file: FileItem) {
    try {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(file.path)
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open video with"))
    } catch (_: Exception) {}
}
