package com.filo.filemanager.cast

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.MediaRouteButton
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlayerTransferState
import androidx.media3.common.util.UnstableApi
import com.filo.filemanager.FileItem
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.getMimeTypeForFile
import com.filo.filemanager.ui.theme.LocalAppFont
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata as CastMediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class CastMediaKind {
    NONE,
    IMAGE,
    AUDIO,
    VIDEO
}

data class FiloCastState(
    val isSupported: Boolean = true,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val deviceName: String? = null,
    val mediaKind: CastMediaKind = CastMediaKind.NONE,
    val castingTitle: String? = null,
    val errorMessage: String? = null
)

object FiloCastManager {
    private const val EXTRA_LOCAL_URI = "filo_local_uri"
    private const val EXTRA_LOCAL_PATH = "filo_local_path"
    private const val EXTRA_MIME_TYPE = "filo_mime_type"
    private const val EXTRA_ARTWORK_KEY = "filo_artwork_key"
    private const val EXTRA_ARTWORK_HTTP_URI = "filo_artwork_http_uri"

    private val SUPPORTED_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")

    private val _castState = MutableStateFlow(FiloCastState())
    val castState: StateFlow<FiloCastState> = _castState.asStateFlow()

    @Volatile
    private var initialized = false
    private val initLock = Any()

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _castState.update {
                it.copy(
                    isConnecting = true,
                    deviceName = session.castDevice?.friendlyName,
                    errorMessage = null
                )
            }
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            _castState.update {
                it.copy(
                    isConnected = true,
                    isConnecting = false,
                    deviceName = session.castDevice?.friendlyName ?: "Cast device",
                    errorMessage = null
                )
            }
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            _castState.update {
                it.copy(
                    isConnected = false,
                    isConnecting = false,
                    deviceName = null,
                    errorMessage = "Could not connect to Cast device (code $error). Make sure both devices are on the same Wi-Fi network."
                )
            }
        }

        override fun onSessionEnding(session: CastSession) {
            _castState.update { it.copy(isConnecting = false) }
        }

        override fun onSessionEnded(session: CastSession, error: Int) {
            val errMsg = if (error != 0) "Cast session disconnected (code $error)." else null
            _castState.update {
                it.copy(
                    isConnected = false,
                    isConnecting = false,
                    deviceName = null,
                    mediaKind = CastMediaKind.NONE,
                    castingTitle = null,
                    errorMessage = errMsg
                )
            }
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            _castState.update {
                it.copy(
                    isConnecting = true,
                    deviceName = session.castDevice?.friendlyName
                )
            }
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            _castState.update {
                it.copy(
                    isConnected = true,
                    isConnecting = false,
                    deviceName = session.castDevice?.friendlyName ?: "Cast device",
                    errorMessage = null
                )
            }
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            _castState.update {
                it.copy(
                    isConnected = false,
                    isConnecting = false,
                    deviceName = null,
                    errorMessage = "Failed to resume Cast session (code $error)."
                )
            }
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            _castState.update { it.copy(isConnected = false, isConnecting = false) }
        }
    }

    fun isPlayServicesCastAvailable(context: Context): Boolean {
        return try {
            val status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
            status == ConnectionResult.SUCCESS
        } catch (_: Throwable) {
            false
        }
    }

    fun initialize(context: Context): CastContext? {
        if (!isPlayServicesCastAvailable(context)) {
            _castState.update {
                it.copy(
                    isSupported = false,
                    errorMessage = null
                )
            }
            return null
        }

        return try {
            val ctx = CastContext.getSharedInstance(context.applicationContext)
            synchronized(initLock) {
                if (!initialized) {
                    ctx.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
                    val active = ctx.sessionManager.currentCastSession
                    if (active != null && active.isConnected) {
                        _castState.update {
                            it.copy(
                                isSupported = true,
                                isConnected = true,
                                isConnecting = false,
                                deviceName = active.castDevice?.friendlyName ?: "Cast device"
                            )
                        }
                    } else {
                        _castState.update { it.copy(isSupported = true) }
                    }
                    initialized = true
                }
            }
            ctx
        } catch (t: Throwable) {
            android.util.Log.w("FiloCastManager", "CastContext init unavailable", t)
            _castState.update { it.copy(isSupported = false) }
            null
        }
    }

    fun clearError() {
        _castState.update { it.copy(errorMessage = null) }
    }

    fun reportError(message: String) {
        _castState.update { it.copy(errorMessage = message) }
    }

    fun updateActiveMedia(kind: CastMediaKind, title: String?) {
        _castState.update { it.copy(mediaKind = kind, castingTitle = title) }
    }

    fun stopCasting(context: Context) {
        try {
            val ctx = initialize(context) ?: return
            ctx.sessionManager.endCurrentSession(true)
            _castState.update {
                it.copy(
                    isConnected = false,
                    isConnecting = false,
                    deviceName = null,
                    mediaKind = CastMediaKind.NONE,
                    castingTitle = null,
                    errorMessage = null
                )
            }
        } catch (e: Exception) {
            _castState.update {
                it.copy(errorMessage = "Failed to stop casting: ${e.localizedMessage ?: "unknown error"}")
            }
        }
    }

    suspend fun castImage(context: Context, file: FileItem): Result<String> {
        val castCtx = initialize(context)
            ?: return Result.failure(IllegalStateException("Google Play Services is required for casting."))
        val session = castCtx.sessionManager.currentCastSession
        if (session == null || !session.isConnected) {
            return Result.failure(IllegalStateException("No Cast device connected."))
        }

        val ext = file.name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isNotEmpty() && ext !in SUPPORTED_IMAGE_EXTS) {
            val msg = "Image format .$ext is not supported for casting."
            reportError(msg)
            return Result.failure(IllegalArgumentException(msg))
        }

        val hostedResult = withContext(Dispatchers.IO) {
            CastMediaHttpServer.registerMedia(
                context = context,
                path = file.path,
                preferredMimeType = null,
                transcodeHeifImages = true
            )
        }
        val hosted = hostedResult.getOrElse { err ->
            val msg = err.message ?: "Unable to prepare image for casting."
            reportError(msg)
            return Result.failure(err)
        }

        val remoteMediaClient = session.remoteMediaClient
        if (remoteMediaClient == null) {
            val msg = "Cast receiver media channel is not ready."
            reportError(msg)
            return Result.failure(IllegalStateException(msg))
        }

        val meta = CastMediaMetadata(CastMediaMetadata.MEDIA_TYPE_PHOTO).apply {
            putString(CastMediaMetadata.KEY_TITLE, file.name)
        }
        val mediaInfo = MediaInfo.Builder(hosted.url)
            .setStreamType(MediaInfo.STREAM_TYPE_NONE)
            .setContentType(hosted.mimeType)
            .setMetadata(meta)
            .build()

        val loadReq = MediaLoadRequestData.Builder()
            .setMediaInfo(mediaInfo)
            .build()

        return withContext(Dispatchers.Main) {
            try {
                remoteMediaClient.load(loadReq).setResultCallback { result ->
                    if (!result.status.isSuccess) {
                        reportError("Failed to display image on Cast device (${result.status.statusMessage ?: result.status.statusCode}).")
                    } else {
                        _castState.update {
                            it.copy(
                                isConnected = true,
                                deviceName = session.castDevice?.friendlyName ?: it.deviceName,
                                mediaKind = CastMediaKind.IMAGE,
                                castingTitle = file.name,
                                errorMessage = null
                            )
                        }
                    }
                }
                Result.success(session.castDevice?.friendlyName ?: "Cast device")
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to cast image."
                reportError(msg)
                Result.failure(e)
            }
        }
    }

    /**
     * Builds a MediaItem with metadata extras storing the original local path so
     * CastPlayer can seamlessly swap between local file:// / content:// URIs and
     * LAN HTTP URLs when transferring between local ExoPlayer and remote Cast devices.
     */
    fun buildCastAwareMediaItem(
        context: Context,
        path: String,
        title: String,
        artist: String? = null,
        mimeType: String? = null,
        artworkBytes: ByteArray? = null,
        isRemoteActive: Boolean = false
    ): MediaItem {
        val localUri = if (path.startsWith("content://") || path.startsWith("http://") || path.startsWith("https://")) {
            Uri.parse(path)
        } else {
            Uri.fromFile(File(path))
        }
        val resolvedMime = mimeType ?: getMimeTypeForFile(title).takeIf { it != "*/*" }
        val artHttpUrl = if (artworkBytes != null && CastMediaHttpServer.hasLanNetwork(context)) {
            CastMediaHttpServer.registerArtwork(context, path, artworkBytes)
        } else null

        val extras = Bundle().apply {
            putString(EXTRA_LOCAL_URI, localUri.toString())
            putString(EXTRA_LOCAL_PATH, path)
            if (resolvedMime != null) putString(EXTRA_MIME_TYPE, resolvedMime)
            if (artHttpUrl != null) putString(EXTRA_ARTWORK_HTTP_URI, artHttpUrl)
        }

        val targetUri: Uri = if (isRemoteActive) {
            val hosted = CastMediaHttpServer.registerMedia(context, path, resolvedMime)
            hosted.getOrNull()?.let { Uri.parse(it.url) } ?: localUri
        } else {
            localUri
        }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setExtras(extras)
        if (!artist.isNullOrBlank()) metadataBuilder.setArtist(artist)
        if (artHttpUrl != null) metadataBuilder.setArtworkUri(Uri.parse(artHttpUrl))

        return MediaItem.Builder()
            .setMediaId(localUri.toString())
            .setUri(targetUri)
            .apply {
                if (resolvedMime != null) setMimeType(resolvedMime)
            }
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    fun convertMediaItemForTarget(context: Context, item: MediaItem, toRemote: Boolean): MediaItem {
        val extras = item.mediaMetadata.extras
        val localPath = extras?.getString(EXTRA_LOCAL_PATH)
        val localUriStr = extras?.getString(EXTRA_LOCAL_URI) ?: item.mediaId.takeIf { it.isNotEmpty() }
        val storedMime = extras?.getString(EXTRA_MIME_TYPE) ?: item.localConfiguration?.mimeType

        if (toRemote) {
            val sourcePath = localPath ?: localUriStr ?: return item
            val hosted = CastMediaHttpServer.registerMedia(context, sourcePath, storedMime)
            return hosted.fold(
                onSuccess = { media ->
                    item.buildUpon()
                        .setUri(Uri.parse(media.url))
                        .setMimeType(media.mimeType)
                        .build()
                },
                onFailure = { err ->
                    reportError(err.message ?: "Connect to Wi-Fi to cast local media.")
                    item
                }
            )
        } else {
            val uriStr = localUriStr ?: return item
            return item.buildUpon()
                .setUri(Uri.parse(uriStr))
                .apply {
                    if (storedMime != null) setMimeType(storedMime)
                }
                .build()
        }
    }

    @OptIn(UnstableApi::class)
    fun buildCastPlayer(
        context: Context,
        localPlayer: Player
    ): CastPlayer? {
        initialize(context) ?: return null
        return try {
            CastPlayer.Builder(context)
                .setLocalPlayer(localPlayer)
                .setTransferCallback { previousPlayer, newPlayer ->
                    val transferState = PlayerTransferState.fromPlayer(previousPlayer)
                    val isRemoteTarget = newPlayer !== localPlayer
                    val converted = transferState.mediaItems.map { item ->
                        convertMediaItemForTarget(context, item, toRemote = isRemoteTarget)
                    }
                    transferState.buildUpon()
                        .setMediaItems(converted)
                        .build()
                        .setToPlayer(newPlayer)
                }
                .build()
        } catch (t: Throwable) {
            android.util.Log.w("FiloCastManager", "Failed to create CastPlayer", t)
            null
        }
    }
}

/**
 * Reusable Cast button following Media3 Compose `MediaRouteButton` with graceful
 * fallback message when Google Play Services / Cast isn't available on the device.
 */
@OptIn(UnstableApi::class)
@Composable
fun FiloCastButton(
    tint: Color = Color.White,
    onUnavailableClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val castState by FiloCastManager.castState.collectAsState()

    LaunchedEffect(context) {
        FiloCastManager.initialize(context)
    }

    if (castState.isSupported) {
        CompositionLocalProvider(LocalContentColor provides tint) {
            MediaRouteButton(modifier = modifier)
        }
    } else {
        IconButton(
            onClick = {
                onUnavailableClick("Casting is unavailable on this device (Google Play Services required).")
            },
            modifier = modifier
        ) {
            Icon(
                imageVector = Icons.Outlined.Cast,
                contentDescription = "Cast unavailable",
                tint = tint.copy(alpha = 0.65f)
            )
        }
    }
}

/**
 * Compact status pill shown while casting or connecting, with a Stop Casting action.
 */
@Composable
fun FiloCastStatusBanner(
    castState: FiloCastState,
    onStopCasting: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    darkOverlay: Boolean = false
) {
    val colors = ExpressiveTheme.colors
    val containerBg = if (darkOverlay) Color(0xFF18181E).copy(alpha = 0.90f) else colors.container
    val primaryText = if (darkOverlay) Color.White else colors.text
    val secondaryText = if (darkOverlay) Color.White.copy(alpha = 0.72f) else colors.muted
    val borderCol = if (darkOverlay) Color.White.copy(alpha = 0.16f) else colors.line.copy(alpha = colors.lineAlpha)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AnimatedVisibility(
            visible = castState.isConnected || castState.isConnecting,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = containerBg,
                border = BorderStroke(1.dp, borderCol)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (castState.isConnecting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.CastConnected,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (castState.isConnecting) {
                                "Connecting to ${castState.deviceName ?: "Cast device"}…"
                            } else {
                                "Casting to ${castState.deviceName ?: "TV"}"
                            },
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = castState.castingTitle
                        if (!sub.isNullOrBlank()) {
                            Text(
                                text = sub,
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.sp,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = ExpressiveTokens.OrionRose.copy(alpha = 0.18f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onStopCasting)
                    ) {
                        Text(
                            text = "Stop",
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ExpressiveTokens.OrionRose,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = castState.errorMessage != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ExpressiveTokens.OrionRose.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, ExpressiveTokens.OrionRose.copy(alpha = 0.36f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = castState.errorMessage ?: "",
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissError, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Outlined.Close, "Dismiss", tint = secondaryText, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
