package com.filo.filemanager.ui

import android.content.Intent
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.FileDetails
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.ui.expressive.*
import com.filo.filemanager.ui.theme.LocalAppFont
import com.filo.filemanager.ui.theme.SiftTheme
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun getDynamicCornerShape(defaultRadius: Float, cornerRoundness: Float): RoundedCornerShape {
    return RoundedCornerShape((defaultRadius * (cornerRoundness * 2)).coerceIn(0f, 100f).dp)
}

@Composable
fun SiftApp(
    state: AppState,
    onActionOrig: (AppAction) -> Unit,
    snackbarHostState: androidx.compose.material3.SnackbarHostState,
    windowWidthSizeClass: androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
) {
    val isWideScreen = windowWidthSizeClass != WindowWidthSizeClass.Compact

    val haptics = com.filo.filemanager.haptics.rememberHapticsController { state.haptics }
    androidx.compose.runtime.CompositionLocalProvider(
        com.filo.filemanager.haptics.LocalHaptics provides haptics,
        LocalIconShapeType provides state.activeIconShape
    ) {
        val onAction: (AppAction) -> Unit = androidx.compose.runtime.remember(haptics, onActionOrig) { { action ->
            when (action) {
                is AppAction.DeleteSelectedFiles,
                is AppAction.PermanentlyDeleteTrashFiles,
                is AppAction.DeleteSelectedCleanerFiles -> haptics.delete()
                is AppAction.SetClipboard,
                is AppAction.PasteClipboard -> haptics.copyPaste()
                is AppAction.OpenFileViewer,
                is AppAction.PlayAudio -> haptics.fileOpen()
                is AppAction.SetShowSettingsScreen,
                is AppAction.ToggleHapticsMaster,
                is AppAction.ToggleHapticsOption,
                is AppAction.SetRecycleBinSettings -> haptics.settingsToggle()
                is AppAction.SetCleanerScreenVisible,
                is AppAction.SetCleanerCategory,
                is AppAction.SelectAllCleanerFiles,
                is AppAction.ClearCleanerSelection -> haptics.cleaner()
                is AppAction.CreateFolder,
                is AppAction.CreateFile -> haptics.fab()
                is AppAction.Reload,
                is AppAction.LoadFileDetails,
                is AppAction.AuthSuccess,
                is AppAction.SetGoogleDriveAuthStatus,
                is AppAction.SetMegaAuthStatus,
                is AppAction.SetDropboxAuthStatus,
                is AppAction.AutoRequestAccess -> {}
                else -> haptics.tap()
            }
            onActionOrig(action)
        } }

    BackHandler(enabled = state.isSelectionMode) {
        onAction(AppAction.ClearSelection)
    }

    val isDark = when (state.themeMode) {
        com.filo.filemanager.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        com.filo.filemanager.ThemeMode.DARK -> true
        com.filo.filemanager.ThemeMode.LIGHT -> false
    }

    SiftTheme(
        darkTheme = isDark,
        darkSurfaceStyle = state.darkSurfaceStyle,
        lightSurfaceStyle = state.lightSurfaceStyle,
        isMonochrome = state.isMonochrome,
        dynamicColor = state.useDynamicSystemTheme,
        customHue = state.themeHue,
        lightnessOffset = state.themeLightnessOffset,
        fontStyle = state.fontStyle,
        textDecorations = state.textDecorations,
        mainTextScale = state.mainTextScale,
        subTextScale = state.subTextScale,
        invertText = state.invertText,
        cornerRoundness = state.cornerRoundness,
        iconShape = state.activeIconShape,
        cardSurfaceStyle = state.cardSurfaceStyle,
        backgroundStyle = state.backgroundStyle,
        listDensity = state.listDensity,
        showNavLabels = state.showNavLabels,
        showFileExtensions = state.showFileExtensions
    ) {
        var returnToCleanerOnCategoryBack by remember { mutableStateOf(false) }
        var returnToSettingsOnCategoryBack by remember { mutableStateOf(false) }
        if (state.showMegaPopup) {
            if (state.isMegaAuthenticated) {
                ExpressiveConfirmationSheet(
                    title = "Log out of Mega?",
                    subtitle = state.megaAccountEmail ?: "Connected account",
                    confirmLabel = stringResource(R.string.logout_action),
                    cancelLabel = stringResource(R.string.cancel),
                    onConfirm = {
                        onAction(AppAction.SetMegaAuthStatus(false, null, null))
                        onAction(AppAction.SetShowMegaPopup(false))
                        if (state.location.startsWith("mega")) {
                            onAction(AppAction.SetLocation(android.os.Environment.getExternalStorageDirectory().absolutePath))
                        }
                    },
                    onDismissRequest = {
                        onAction(AppAction.SetShowMegaPopup(false))
                    }
                )
            } else {
                CloudLoginBottomSheet(
                    providerName = "Mega",
                    providerIcon = Icons.Outlined.Cloud,
                    providerCategory = "archives",
                    errorMessage = state.megaLoginError,
                    registerUrl = "https://mega.io/register",
                    recoveryUrl = "https://mega.io/recovery",
                    onLogin = { email, password ->
                        onAction(AppAction.SetMegaAuthStatus(true, email, password))
                    },
                    onDismissRequest = {
                        onAction(AppAction.SetShowMegaPopup(false))
                    }
                )
            }
        }

        if (!state.isAppLocked && state.authRequestReason != null && state.authRequestPath != null) {
            AuthDialog(
                reason = state.authRequestReason,
                errorMessage = state.authErrorMessage,
                isBiometricEnabled = state.isBiometricEnabled,
                isDefaultPassword = state.isDefaultLockPassword,
                onDismiss = { onAction(AppAction.CancelAuth) },
                onConfirm = { password ->
                    onAction(AppAction.AuthSuccess(
                        reason = state.authRequestReason,
                        path = state.authRequestPath,
                        fileId = state.authRequestFileId,
                        folderName = state.authRequestFolderName,
                        password = password
                    ))
                },
                onShowToast = { onAction(AppAction.ShowToast(it)) }
            )
        }

        val isAppReducedMotion = com.filo.filemanager.ui.expressive.LocalReducedMotion.current
        val modalEnter = if (isAppReducedMotion) {
            fadeIn(androidx.compose.animation.core.snap())
        } else {
            slideInVertically(
                animationSpec = tween(240, easing = ExpressiveMotion.SmoothEasing)
            ) { (it * 0.06f).toInt() } +
            fadeIn(animationSpec = tween(210, easing = ExpressiveMotion.SmoothEasing))
        }
        val modalExit = if (isAppReducedMotion) {
            fadeOut(androidx.compose.animation.core.snap())
        } else {
            slideOutVertically(
                animationSpec = tween(200, easing = ExpressiveMotion.EmphasizedEasing)
            ) { (it * 0.06f).toInt() } +
            fadeOut(animationSpec = tween(180, easing = ExpressiveMotion.EmphasizedEasing))
        }

        Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = com.filo.filemanager.ui.expressive.ExpressiveTheme.colors.bg,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxSize()
        ) {
            // Hoisted stable background layer drawn once behind navigation (never recomposed or animated during screen transitions)
            com.filo.filemanager.ui.expressive.FiloBackground(modifier = Modifier.fillMaxSize())

            val currentScreen = when {
                state.showTrashScreen -> "trash"
                state.showCleanerScreen -> "cleaner"
                state.showVaultScreen -> "vault"
                state.showSettingsScreen -> "settings"
                else -> state.location
            }
            val isModalScreen = currentScreen in setOf("cleaner", "trash", "settings", "vault")

            if (isWideScreen) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Sidebar(
                        state = state,
                        currentLocation = state.location,
                        cornerRoundness = state.cornerRoundness,
                        onLocationSelected = {
                            onAction(AppAction.SetLocation(it))
                        },
                        modifier = Modifier.width(280.dp)
                    )
                    MainContent(
                        state = state,
                        onAction = onAction,
                        snackbarHostState = snackbarHostState,
                        returnToCleanerOnCategoryBack = returnToCleanerOnCategoryBack,
                        onResetReturnToCleaner = { returnToCleanerOnCategoryBack = false },
                        onSetReturnToCleaner = { returnToCleanerOnCategoryBack = it },
                        returnToSettingsOnCategoryBack = returnToSettingsOnCategoryBack,
                        onResetReturnToSettings = { returnToSettingsOnCategoryBack = false },
                        onSetReturnToSettings = { returnToSettingsOnCategoryBack = it },
                        modifier = Modifier.weight(1f)
                    )
                    if (state.selectedFiles.isNotEmpty()) {
                        val file = state.files.find { it.id == state.selectedFiles.first() }
                        DetailsPane(
                            file = file,
                            cornerRoundness = state.cornerRoundness,
                            onClose = { onAction(AppAction.ClearSelection) },
                            modifier = Modifier.width(320.dp).background(ExpressiveTheme.colors.container.copy(alpha = 0.7f))
                        )
                    }
                }
            } else {
                MainContent(
                    state = state,
                    onAction = onAction,
                    snackbarHostState = snackbarHostState,
                    returnToCleanerOnCategoryBack = returnToCleanerOnCategoryBack,
                    onResetReturnToCleaner = { returnToCleanerOnCategoryBack = false },
                    onSetReturnToCleaner = { returnToCleanerOnCategoryBack = it },
                    returnToSettingsOnCategoryBack = returnToSettingsOnCategoryBack,
                    onResetReturnToSettings = { returnToSettingsOnCategoryBack = false },
                    onSetReturnToSettings = { returnToSettingsOnCategoryBack = it },
                    modifier = Modifier.fillMaxSize()
                )
            }




            if (state.showBatchRenameDialog) {
                val selectedFilesList = state.files.filter { state.selectedFiles.contains(it.id) }.sortedBy { it.name }.map { it.name }
                val firstFile = state.files.find { it.id == state.selectedFiles.firstOrNull() }
                val initialName = firstFile?.name?.substringBeforeLast(".") ?: ""
                val initialExt = if (firstFile?.name?.contains(".") == true) firstFile.name.substringAfterLast(".") else ""
                BatchRenameDialog(
                    initialBaseName = initialName,
                    initialExtension = initialExt,
                    selectedFileNames = selectedFilesList,
                    cornerRoundness = state.cornerRoundness,
                    onDismiss = { onAction(AppAction.SetShowBatchRenameDialog(false)) },
                    onRename = { base, ext, pad, start, isPrefix, style ->
                        onAction(AppAction.BatchRenameFiles(base, ext, pad, start, isPrefix, style))
                    }
                )
            }

            var lastViewingFile by remember { mutableStateOf<FileItem?>(null) }
            if (state.viewingFile != null) {
                lastViewingFile = state.viewingFile
            }
            val viewerTransition = updateTransition(
                targetState = state.viewingFile != null,
                label = "file_viewer_transition"
            )
            LaunchedEffect(viewerTransition.currentState, viewerTransition.targetState) {
                if (!viewerTransition.currentState && !viewerTransition.targetState) {
                    lastViewingFile = null
                }
            }

            viewerTransition.AnimatedVisibility(
                visible = { it },
                enter = modalEnter,
                exit = modalExit
            ) {
            val viewingFile = state.viewingFile ?: lastViewingFile
            if (viewingFile != null) {
                val viewingExt = viewingFile.name.substringAfterLast('.', "").lowercase(java.util.Locale.getDefault())
                val isViewingImage = viewingFile.type == "image" || viewingExt in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")
                val isViewingVideo = viewingFile.type == "video" || viewingExt in setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts")
                if (isViewingImage) {
                    val baseImages = state.files.filter {
                        val fExt = it.name.substringAfterLast('.', "").lowercase(java.util.Locale.getDefault())
                        it.type == "image" || fExt in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")
                    }
                    val imageFiles = if (baseImages.none { it.id == viewingFile.id }) listOf(viewingFile) + baseImages else baseImages
                    val initialIndex = imageFiles.indexOfFirst { it.id == viewingFile.id }.coerceAtLeast(0)
                    ImageViewerScreen(
                        files = imageFiles,
                        initialIndex = initialIndex,
                        cornerRoundness = state.cornerRoundness,
                        onAction = onAction,
                        onClose = { onAction(AppAction.CloseFileViewer) },
                        onDeleteClick = { file ->
                            onAction(AppAction.ClearSelection)
                            onAction(AppAction.ToggleSelection(file.id))
                            onAction(AppAction.DeleteSelectedFiles)
                        },
                        onNavigateToFolder = { path ->
                            onAction(AppAction.SetLocation(path))
                        }
                    )
                } else if (isViewingVideo) {
                    val baseVideos = state.files.filter {
                        val fExt = it.name.substringAfterLast('.', "").lowercase(java.util.Locale.getDefault())
                        it.type == "video" || fExt in setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts")
                    }
                    val videoFiles = if (baseVideos.none { it.id == viewingFile.id }) listOf(viewingFile) + baseVideos else baseVideos
                    val initialIndex = videoFiles.indexOfFirst { it.id == viewingFile.id }.coerceAtLeast(0)
                    VideoPlayerScreen(
                        files = videoFiles,
                        initialIndex = initialIndex,
                        onClose = { onAction(AppAction.CloseFileViewer) },
                        onDeleteClick = { file ->
                            onAction(AppAction.ClearSelection)
                            onAction(AppAction.ToggleSelection(file.id))
                            onAction(AppAction.DeleteSelectedFiles)
                            onAction(AppAction.CloseFileViewer)
                        },
                        onShowToast = { msg -> onAction(AppAction.ShowToast(msg)) }
                    )
                } else {
                    val isDocumentViewerFile = viewingExt in setOf("pdf", "pptx", "pptm", "ppt", "ppsx", "pps", "odp")
                    val isRichDocumentFile = viewingExt in setOf("docx", "doc", "rtf", "odt")
                    val isSpreadsheetFile = viewingExt in setOf("xlsx", "xlsm", "xls", "ods", "csv", "tsv")
                    val isBookOrComicFile = viewingExt in setOf("epub", "cbz", "cbr")
                    val isPlainText = viewingExt in TEXT_VIEWABLE_EXTENSIONS ||
                        (viewingExt.isEmpty() && viewingFile.name.startsWith("."))
                    val isViewerDark = when (state.viewerThemeMode) {
                        com.filo.filemanager.ViewerThemeMode.SYSTEM -> isDark
                        com.filo.filemanager.ViewerThemeMode.DARK -> true
                        com.filo.filemanager.ViewerThemeMode.LIGHT -> false
                    }
                    SiftTheme(
                        darkTheme = isViewerDark,
                        darkSurfaceStyle = state.darkSurfaceStyle,
                        lightSurfaceStyle = state.lightSurfaceStyle,
                        isMonochrome = state.isMonochrome,
                        dynamicColor = state.useDynamicSystemTheme,
                        customHue = state.themeHue,
                        lightnessOffset = state.themeLightnessOffset,
                        fontStyle = state.fontStyle,
                        textDecorations = state.textDecorations,
                        mainTextScale = state.mainTextScale,
                        subTextScale = state.subTextScale,
                        invertText = state.invertText,
                        cornerRoundness = state.cornerRoundness,
                        iconShape = state.activeIconShape,
                        cardSurfaceStyle = state.cardSurfaceStyle,
                        backgroundStyle = state.backgroundStyle,
                        listDensity = state.listDensity,
                        showNavLabels = state.showNavLabels,
                        showFileExtensions = state.showFileExtensions
                    ) {
                        when {
                            isDocumentViewerFile -> {
                                DocumentViewerScreen(
                                    fileItem = viewingFile,
                                    onClose = { onAction(AppAction.CloseFileViewer) },
                                    onAction = onAction,
                                    cornerRoundness = state.cornerRoundness,
                                    isViewerDark = isViewerDark
                                )
                            }
                            isBookOrComicFile -> {
                                BookAndComicViewerScreen(
                                    fileItem = viewingFile,
                                    isViewerDark = isViewerDark,
                                    onClose = { onAction(AppAction.CloseFileViewer) },
                                    onAction = onAction
                                )
                            }
                            isRichDocumentFile -> {
                                com.filo.filemanager.ui.office.RichDocumentViewerScreen(
                                    fileItem = viewingFile,
                                    onClose = { onAction(AppAction.CloseFileViewer) },
                                    onAction = onAction
                                )
                            }
                            isSpreadsheetFile -> {
                                com.filo.filemanager.ui.office.SpreadsheetViewerScreen(
                                    fileItem = viewingFile,
                                    onClose = { onAction(AppAction.CloseFileViewer) },
                                    onAction = onAction
                                )
                            }
                            isPlainText || viewingFile.type == "doc" -> {
                                TextEditorViewerScreen(
                                    fileItem = viewingFile,
                                    onClose = { onAction(AppAction.CloseFileViewer) },
                                    onAction = onAction,
                                    onFileSaved = { onAction(AppAction.Reload) }
                                )
                            }
                            else -> {
                                FileViewerScreen(
                                    fileItem = viewingFile,
                                    onClose = { onAction(AppAction.CloseFileViewer) },
                                    cornerRoundness = state.cornerRoundness
                                )
                            }
                        }
                    }
                }
            }
            }

        }

    if (state.isAppLocked) {
        AppLockOverlay(
            isBiometricEnabled = state.isBiometricEnabled,
            isDefaultPassword = state.isDefaultLockPassword,
            errorMessage = state.appLockErrorMessage,
            onUnlock = { password -> onAction(AppAction.UnlockApp(password)) }
        )
    }
    } // end root Lock Box
    } // end SiftTheme
    } // end CompositionLocalProvider
} // end SiftApp

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MainContent(
    state: AppState,
    onAction: (AppAction) -> Unit,
    snackbarHostState: SnackbarHostState,
    returnToCleanerOnCategoryBack: Boolean = false,
    onResetReturnToCleaner: () -> Unit = {},
    onSetReturnToCleaner: (Boolean) -> Unit = {},
    returnToSettingsOnCategoryBack: Boolean = false,
    onResetReturnToSettings: () -> Unit = {},
    onSetReturnToSettings: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = com.filo.filemanager.haptics.LocalHaptics.current
    val context = LocalContext.current
    val isDark = when (state.themeMode) {
        com.filo.filemanager.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        com.filo.filemanager.ThemeMode.DARK -> true
        com.filo.filemanager.ThemeMode.LIGHT -> false
    }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var extractTargetFile by remember { mutableStateOf<FileItem?>(null) }
    var viewingArchive by remember { mutableStateOf<FileItem?>(null) }
    var showArchiveOptionsFor by remember { mutableStateOf<FileItem?>(null) }
    var fileForSafExtraction by remember { mutableStateOf<FileItem?>(null) }
    
    val archiveViewModel: com.filo.filemanager.archive.ArchiveViewModel = viewModel()
    val archiveProgress by archiveViewModel.archiveProgress.collectAsState()
    
    val safExtractLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null && fileForSafExtraction != null) {
            val file = fileForSafExtraction!!
            val sourceUri = if (file.path.startsWith("content://")) android.net.Uri.parse(file.path) else android.net.Uri.fromFile(File(file.path))
            archiveViewModel.extract(sourceUri, uri)
            showArchiveOptionsFor = null
            fileForSafExtraction = null
        }
    }
    
    var isExtracting by remember { mutableStateOf(false) }
    // Search is always visible in the new header design
    var infoDialogFile by remember { mutableStateOf<FileItem?>(null) }
    var exportPdfTargetFile by remember { mutableStateOf<FileItem?>(null) }
    var exportImagesTargetFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var fileToDelete by remember { mutableStateOf<FileItem?>(null) }
    var fileDetails by remember { mutableStateOf<FileDetails?>(null) }
    var backProgress by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var capturedTargetFolderName by remember { mutableStateOf<String?>(null) }
    var pillNavExpanded by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showFirstTimeHideWarning by remember { mutableStateOf(false) }
    var pendingHideFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }

    LaunchedEffect(state.unlockedFileToOpen) {
        state.unlockedFileToOpen?.let { file ->
            when {
                file.type == "folder" -> {
                    if (state.query.isNotEmpty()) {
                        focusManager.clearFocus()
                        onAction(AppAction.SetQuery(""))
                    }
                    onAction(AppAction.SetLocation(file.path, file.name))
                }
                isArchiveFileName(file.name) -> {
                    showArchiveOptionsFor = file
                }
                else -> {
                    handleFileOpen(file, context, state, focusManager, onAction)
                }
            }
            onAction(AppAction.ClearUnlockedFileToOpen)
        }
    }
    
    LaunchedEffect(state.isPasteComplete) {
        if (state.isPasteComplete) {
            val fileCount = state.clipboardPaths.size
            snackbarHostState.showSnackbar("Pasted $fileCount item(s) into ${capturedTargetFolderName ?: "folder"}")
            capturedTargetFolderName = null
        }
    }

    val launchDrivePicker = rememberDrivePickerLauncher { success, pickedIds ->
        if (success) {
            pickedIds?.let { onAction(AppAction.SetDrivePickedIds(it)) }
            onAction(AppAction.SetLocation("drive"))
        }
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
            if (account?.email != null) {
                onAction(AppAction.SetGoogleDriveAuthStatus(true, account.email!!))
                launchDrivePicker()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            onAction(AppAction.SetErrorMessage("Google Login Failed: ${e.message}"))
        }
    }

    val authRecoverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            onAction(AppAction.ClearRecoverableAuthIntent)
            onAction(AppAction.Reload)
        } else {
            onAction(AppAction.ClearRecoverableAuthIntent)
        }
    }

    LaunchedEffect(infoDialogFile) {
        if (infoDialogFile != null) {
            onAction(AppAction.LoadFileDetails(infoDialogFile!!.path) { fileDetails = it })
        } else {
            fileDetails = null
        }
    }
    
    val isImeVisible = androidx.compose.foundation.layout.WindowInsets.Companion.isImeVisible
    BackHandler(enabled = state.query.isNotEmpty() && !isImeVisible) {
        focusManager.clearFocus()
        onAction(AppAction.SetQuery(""))
    }

    BackHandler(enabled = state.selectedFiles.isNotEmpty()) {
        onAction(AppAction.ClearSelection)
    }

    val canDualPaneGoBack = if (state.dualPaneMode != com.filo.filemanager.DualPaneMode.OFF) {
        if (state.activePaneSide == com.filo.filemanager.PaneSide.LEFT) {
            state.driveFolderStack.isNotEmpty() || state.location != "home"
        } else {
            state.secondPaneState.folderStack.isNotEmpty() || state.secondPaneState.location != "home"
        }
    } else false

    val targetLocation = when {
        state.showTrashScreen -> "trash"
        state.showCleanerScreen -> "cleaner"
        state.showVaultScreen -> "vault"
        state.showSettingsScreen -> "settings"
        else -> state.location
    }
    val isModalScreen = targetLocation in setOf("cleaner", "trash", "settings", "vault")

    androidx.activity.compose.PredictiveBackHandler(
        enabled = !isModalScreen && (if (state.dualPaneMode != com.filo.filemanager.DualPaneMode.OFF) canDualPaneGoBack else (state.selectedFiles.isEmpty() && state.query.isEmpty() && state.location != "home"))
    ) { progress ->
        try {
            progress.collect { backEvent ->
                backProgress = backEvent.progress
            }
            if (state.dualPaneMode != com.filo.filemanager.DualPaneMode.OFF) {
                onAction(AppAction.NavigateBackInPane(state.activePaneSide))
            } else if (state.location.startsWith("category/")) {
                if (returnToCleanerOnCategoryBack) {
                    onResetReturnToCleaner()
                    if (returnToSettingsOnCategoryBack) {
                        onResetReturnToSettings()
                        onAction(AppAction.SetShowSettingsScreen(true))
                    }
                    onAction(AppAction.SetLocation("home"))
                    onAction(AppAction.SetCleanerScreenVisible(true))
                } else {
                    onAction(AppAction.SetLocation("home"))
                }
            } else if (state.location.startsWith("/")) {
                val parent = File(state.location).parent
                val extVol = state.externalVolumes.firstOrNull { vol ->
                    val r = vol.rawPath ?: return@firstOrNull false
                    state.location == r || state.location.startsWith("$r/")
                }
                val minRoot = extVol?.rawPath ?: state.sdCardPath?.takeIf { state.location.startsWith(it) } ?: Environment.getExternalStorageDirectory().absolutePath
                if (parent != null && parent.length >= minRoot.length) {
                    onAction(AppAction.SetLocation(parent))
                } else {
                    onAction(AppAction.SetLocation("home"))
                }
            } else if (state.location == "drive" || state.location.startsWith("drive_id:") ||
                       state.location == "mega" || state.location.startsWith("mega_id:") ||
                       state.location == "dropbox" || state.location.startsWith("dropbox_id:") ||
                       com.filo.filemanager.data.SafStorageHelper.isSafLocation(state.location)) {
                onAction(AppAction.NavigateBackInDrive)
            } else {
                onAction(AppAction.SetLocation("home"))
            }
        } catch (e: java.util.concurrent.CancellationException) {
            // Cancelled
        } finally {
            backProgress = 0f
        }
    }
    
    val files = state.files

    

    val exprBg = com.filo.filemanager.ui.expressive.ExpressiveTheme.colors.bg
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        snackbarHost = {
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val isThreeButton = navBottom > 24.dp
            val finalBottomPadding = if (isThreeButton) navBottom + 25.dp else 23.dp
            val toastBottomPadding = finalBottomPadding + 56.dp + 14.dp
            
            ExpressiveToastHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .imePadding()
                    .padding(bottom = toastBottomPadding)
            )
        },
        topBar = {}
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = { focusManager.clearFocus() })
                    }
                    .graphicsLayer {
                        val scale = 1f - (backProgress * 0.1f)
                        scaleX = scale
                        scaleY = scale
                        translationX = backProgress * 150f
                        alpha = 1f - (backProgress * 0.3f)
                    }
            ) {



            val screenKey = when {
                state.showTrashScreen -> "trash"
                state.showCleanerScreen -> "cleaner"
                state.showVaultScreen -> "vault"
                state.showSettingsScreen -> "settings"
                state.location == "home" -> "home"
                state.location == "send" -> "send"
                state.location.startsWith("category/") -> state.location
                state.dualPaneMode != com.filo.filemanager.DualPaneMode.OFF -> "dual_pane"
                else -> "browse"
            }

            if (state.errorMessage != null && screenKey == "home" && state.files.isEmpty() && state.recentFiles.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    OrionTopBar(
                        title = stringResource(R.string.something_went_wrong),
                        subtitle = "FILO",
                        onBack = { onAction(AppAction.Reload) },
                        actions = {
                            OrionSettingsAndTrashActions(
                                onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                                onTrashClick = { onAction(AppAction.SetTrashScreenVisible(true)) },
                                trashBadgeCount = state.trashFiles.size
                            )
                        }
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = 110.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OrionEmptyState(
                            icon = Icons.Outlined.ErrorOutline,
                            title = stringResource(R.string.something_went_wrong),
                            body = state.errorMessage ?: "",
                            accent = ExpressiveTokens.OrionRose,
                            actionLabel = if (state.recoverableAuthIntent != null) {
                                stringResource(R.string.grant_permission)
                            } else {
                                stringResource(R.string.retry)
                            },
                            onAction = {
                                if (state.recoverableAuthIntent != null) {
                                    authRecoverLauncher.launch(state.recoverableAuthIntent)
                                } else {
                                    onAction(AppAction.Reload)
                                }
                            }
                        )
                    }
                }
            } else {

                    val currentState by androidx.compose.runtime.rememberUpdatedState(state)
                    val onFileClickCommon: (com.filo.filemanager.FileItem) -> Unit = remember(onAction, focusManager, context) {
                        { file ->
                            val st = currentState
                            if (file.path.startsWith("/") && file.type != "folder") {
                                onAction(com.filo.filemanager.AppAction.LogRecentAction(file.path, "Opened"))
                            }
                            if (file.isLocked) {
                                onAction(com.filo.filemanager.AppAction.RequestAuth(com.filo.filemanager.AuthReason.OPEN_FILE, file.path, fileId = file.id, folderName = file.name))
                            } else if (st.isSelectionMode) {
                                onAction(com.filo.filemanager.AppAction.ToggleSelection(file.id))
                            } else if (file.type == "folder") {
                                if (st.query.isNotEmpty()) { focusManager.clearFocus(); onAction(com.filo.filemanager.AppAction.SetQuery("")) }
                                onAction(com.filo.filemanager.AppAction.SetLocation(file.path, file.name))
                            } else if (file.name.lowercase().endsWith(".zip") || file.name.lowercase().endsWith(".rar") || file.name.lowercase().endsWith(".tar") || file.name.lowercase().endsWith(".gz") || file.name.lowercase().endsWith(".bz2") || file.name.lowercase().endsWith(".xz")) {
                                showArchiveOptionsFor = file
                            } else {
                                handleFileOpen(file, context, st, focusManager, onAction)
                            }
                        }
                    }
                    val onFileMenuClickCommon: (com.filo.filemanager.FileItem) -> Unit = remember {
                        { file -> infoDialogFile = file }
                    }

                    val isReducedMotion = com.filo.filemanager.ui.expressive.LocalReducedMotion.current
                    val saveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                    fun getNavTabGroup(loc: String): String = when {
                        loc == "home" -> "home"
                        loc == "send" -> "send"
                        loc.startsWith("category/") -> "category"
                        loc == "cleaner" || loc == "trash" || loc == "settings" || loc == "vault" -> "modal"
                        else -> "browse"
                    }
                    val tabOrder = remember { mapOf("home" to 0, "browse" to 1, "send" to 2) }
                    val modalOrder = remember { mapOf("settings" to 0, "vault" to 1, "cleaner" to 2, "trash" to 3) }

                    AnimatedContent(
                        targetState = screenKey,
                        transitionSpec = {
                            if (isReducedMotion) {
                                (fadeIn(animationSpec = androidx.compose.animation.core.snap()))
                                    .togetherWith(
                                        fadeOut(animationSpec = androidx.compose.animation.core.snap())
                                    )
                            } else {
                                val initialGroup = getNavTabGroup(initialState)
                                val targetGroup = getNavTabGroup(targetState)
                                val initialTab = tabOrder[initialGroup]
                                val targetTab = tabOrder[targetGroup]

                                val isTabSwitch = initialTab != null && targetTab != null && initialTab != targetTab
                                com.filo.filemanager.ui.TabSwitchLatencyTracker.onTransitionStart(initialState, targetState)

                                val isForward = when {
                                    // 1. Between distinct main tabs: follow horizontal tab order (Home < Browse < Send)
                                    isTabSwitch -> {
                                        targetTab!! > initialTab!!
                                    }
                                    // 2. From modal to modal (e.g. Cleaner -> Trash)
                                    initialGroup == "modal" && targetGroup == "modal" -> {
                                        val initM = modalOrder[initialState] ?: 0
                                        val targetM = modalOrder[targetState] ?: 0
                                        targetM >= initM
                                    }
                                    // 3. Modal screens: modal is forward relative to main tabs, backward when leaving modal to main tab
                                    targetGroup == "modal" && initialGroup != "modal" && initialGroup != "category" -> true
                                    initialGroup == "modal" && targetGroup != "modal" && targetGroup != "category" -> false
                                    // 4. Modal (Cleaner) <-> Category
                                    initialGroup == "modal" && targetGroup == "category" -> true
                                    initialGroup == "category" && targetGroup == "modal" -> false
                                    // 5. From category to another main tab (browse, send): forward
                                    initialGroup == "category" && targetTab != null && targetTab > 0 -> true
                                    // 6. Home/Main <-> Category
                                    initialGroup != "category" && targetGroup == "category" -> true
                                    initialGroup == "category" && targetGroup != "category" -> false
                                    // 7. Within file paths (folder open vs back navigation)
                                    initialState.startsWith("/") && targetState.startsWith("/") -> {
                                        if (targetState.startsWith(initialState) && targetState != initialState) true
                                        else if (initialState.startsWith(targetState) && initialState != targetState) false
                                        else targetState.length > initialState.length
                                    }
                                    // 8. Default: forward if target path is longer than initial
                                    targetState.length > initialState.length -> true
                                    else -> false
                                }

                                val enterEase = ExpressiveMotion.SmoothEasing
                                val exitEase = ExpressiveMotion.EmphasizedEasing
                                val transform = if (isTabSwitch) {
                                    val enterMs = 230
                                    val exitMs = 200
                                    if (isForward) {
                                        (slideInHorizontally(
                                            animationSpec = tween(enterMs, easing = enterEase)
                                        ) { fullWidth -> fullWidth / 10 } +
                                         fadeIn(
                                            animationSpec = tween(210, easing = enterEase)
                                        )).togetherWith(
                                            slideOutHorizontally(
                                                animationSpec = tween(exitMs, easing = exitEase)
                                            ) { fullWidth -> -fullWidth / 10 } +
                                            fadeOut(
                                                animationSpec = tween(185, easing = exitEase)
                                            )
                                        ).apply {
                                            targetContentZIndex = 1f
                                        }
                                    } else {
                                        (slideInHorizontally(
                                            animationSpec = tween(enterMs, easing = enterEase)
                                        ) { fullWidth -> -fullWidth / 10 } +
                                         fadeIn(
                                            animationSpec = tween(210, easing = enterEase)
                                        )).togetherWith(
                                            slideOutHorizontally(
                                                animationSpec = tween(exitMs, easing = exitEase)
                                            ) { fullWidth -> fullWidth / 10 } +
                                            fadeOut(
                                                animationSpec = tween(185, easing = exitEase)
                                            )
                                        ).apply {
                                            targetContentZIndex = 0f
                                        }
                                    }
                                } else {
                                    val enterMs = 230
                                    val exitMs = 200
                                    if (isForward) {
                                        (slideInHorizontally(
                                            animationSpec = tween(enterMs, easing = enterEase)
                                        ) { fullWidth -> fullWidth / 5 } +
                                         fadeIn(
                                            animationSpec = tween(210, easing = enterEase)
                                        )).togetherWith(
                                            slideOutHorizontally(
                                                animationSpec = tween(exitMs, easing = exitEase)
                                            ) { fullWidth -> -fullWidth / 6 } +
                                            fadeOut(
                                                animationSpec = tween(185, easing = exitEase)
                                            )
                                        ).apply {
                                            targetContentZIndex = 1f
                                        }
                                    } else {
                                        (slideInHorizontally(
                                            animationSpec = tween(enterMs, easing = enterEase)
                                        ) { fullWidth -> -fullWidth / 6 } +
                                         fadeIn(
                                            animationSpec = tween(210, easing = enterEase)
                                        )).togetherWith(
                                            slideOutHorizontally(
                                                animationSpec = tween(exitMs, easing = exitEase)
                                            ) { fullWidth -> fullWidth / 5 } +
                                            fadeOut(
                                                animationSpec = tween(185, easing = exitEase)
                                            )
                                        ).apply {
                                            targetContentZIndex = 0f
                                        }
                                    }
                                }
                                transform using SizeTransform(clip = false)
                            }
                        },
                        label = "screen_content",
                        modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    ) { currentTargetLocation ->
                        saveableStateHolder.SaveableStateProvider(key = currentTargetLocation) {
                        DisposableEffect(currentTargetLocation) {
                            ScreenCompositionTracker.onScreenEnter(currentTargetLocation)
                            TabSwitchLatencyTracker.onTransitionSettled(currentTargetLocation)
                            onDispose {
                                ScreenCompositionTracker.onScreenExit(currentTargetLocation)
                            }
                        }

                        if (currentTargetLocation == "cleaner") {
                            BackHandler(enabled = true) {
                                if (state.currentCleanerCategory != null) {
                                    onAction(AppAction.SetCleanerCategory(null))
                                } else {
                                    onAction(AppAction.SetCleanerScreenVisible(false))
                                }
                            }
                            CleanerScreen(
                                state = state,
                                onAction = onAction,
                                snackbarHostState = snackbarHostState,
                                onNavigateToCategory = { filterKey ->
                                    onSetReturnToCleaner(true)
                                    if (state.showSettingsScreen) {
                                        onSetReturnToSettings(true)
                                        onAction(AppAction.SetShowSettingsScreen(false))
                                    }
                                    onAction(AppAction.SetCleanerScreenVisible(false))
                                    onAction(AppAction.SetLocation("category/$filterKey"))
                                }
                            )
                        } else if (currentTargetLocation == "trash") {
                            BackHandler(enabled = true) {
                                onAction(AppAction.SetTrashScreenVisible(false))
                            }
                            TrashScreen(
                                state = state,
                                onAction = onAction,
                                onClose = { onAction(AppAction.SetTrashScreenVisible(false)) }
                            )
                        } else if (currentTargetLocation == "vault") {
                            BackHandler(enabled = true) {
                                onAction(AppAction.SetVaultScreenVisible(false))
                            }
                            VaultScreen(
                                state = state,
                                onAction = onAction,
                                onOpenFile = { file -> handleFileOpen(file, context, state, focusManager, onAction) },
                                onClose = { onAction(AppAction.SetVaultScreenVisible(false)) }
                            )
                        } else if (currentTargetLocation == "settings") {
                            BackHandler(enabled = true) {
                                onAction(AppAction.SetShowSettingsScreen(false))
                            }
                            SettingsScreen(state = state, onAction = onAction)
                        } else if (currentTargetLocation == "home") {
                            ExpressiveHomeScreen(
                                state = state,
                                onAction = onAction,
                                onMenuClick = {},
                                onTrashClick = { onAction(com.filo.filemanager.AppAction.SetTrashScreenVisible(true)) },
                                onOrganiseClick = { onAction(com.filo.filemanager.AppAction.OrganiseDownloads) },
                                onFileClick = onFileClickCommon,
                                onFileMenuClick = onFileMenuClickCommon,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (currentTargetLocation == "send") {
                            ExpressiveSendScreen(
                                state = state,
                                onAction = onAction,
                                onMenuClick = {},
                                onTrashClick = { onAction(com.filo.filemanager.AppAction.SetTrashScreenVisible(true)) },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (currentTargetLocation == "category/installed_apps") {
                            InstalledAppsScreen(
                                state = state,
                                onAction = onAction,
                                onBack = {
                                    if (returnToCleanerOnCategoryBack) {
                                        onResetReturnToCleaner()
                                        if (returnToSettingsOnCategoryBack) {
                                            onResetReturnToSettings()
                                            onAction(AppAction.SetShowSettingsScreen(true))
                                        }
                                        onAction(AppAction.SetLocation("home"))
                                        onAction(AppAction.SetCleanerScreenVisible(true))
                                    } else {
                                        onAction(com.filo.filemanager.AppAction.SetLocation("home"))
                                    }
                                },
                                onTrashClick = { onAction(com.filo.filemanager.AppAction.SetTrashScreenVisible(true)) },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (currentTargetLocation.startsWith("category/")) {
                            val categoryKey = currentTargetLocation.removePrefix("category/")
                            ExpressiveCategoryDetailScreen(
                                categoryKey = categoryKey,
                                state = state,
                                onAction = onAction,
                                onBack = {
                                    if (returnToCleanerOnCategoryBack) {
                                        onResetReturnToCleaner()
                                        if (returnToSettingsOnCategoryBack) {
                                            onResetReturnToSettings()
                                            onAction(AppAction.SetShowSettingsScreen(true))
                                        }
                                        onAction(AppAction.SetLocation("home"))
                                        onAction(AppAction.SetCleanerScreenVisible(true))
                                    } else {
                                        onAction(com.filo.filemanager.AppAction.SetLocation("home"))
                                    }
                                },
                                onTrashClick = { onAction(com.filo.filemanager.AppAction.SetTrashScreenVisible(true)) },
                                onFileClick = onFileClickCommon,
                                onFileMenuClick = onFileMenuClickCommon,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (state.dualPaneMode != com.filo.filemanager.DualPaneMode.OFF) {
                            com.filo.filemanager.ui.dualpane.DualPaneFileManagerScreen(
                                state = state,
                                mode = state.dualPaneMode,
                                onNavigate = { side, path, name ->
                                    if (side == com.filo.filemanager.PaneSide.LEFT) {
                                        onAction(com.filo.filemanager.AppAction.SetLocation(path, name))
                                    } else {
                                        onAction(com.filo.filemanager.AppAction.SetLocationForPane(path, name))
                                    }
                                },
                                onBack = { side -> onAction(com.filo.filemanager.AppAction.NavigateBackInPane(side)) },
                                onSetActivePane = { side -> onAction(com.filo.filemanager.AppAction.SetActivePane(side)) },
                                onOpenFile = { _, file ->
                                    handleFileTapForPane(
                                        file = file,
                                        state = state,
                                        context = context,
                                        focusManager = focusManager,
                                        onAction = onAction,
                                        onShowArchiveOptions = { showArchiveOptionsFor = it }
                                    )
                                },
                                onDropFile = { sourceSide, file, destSide, mode, conflictResolution ->
                                    onAction(com.filo.filemanager.AppAction.TransferFileBetweenPanes(sourceSide, file, destSide, mode, conflictResolution))
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            ExpressiveBrowseScreen(
                                state = state,
                                onAction = onAction,
                                onFileClick = onFileClickCommon,
                                onFileMenuClick = onFileMenuClickCommon,
                                onMenuClick = {},
                                onTrashClick = { onAction(com.filo.filemanager.AppAction.SetTrashScreenVisible(true)) },
                                onOrganiseClick = { onAction(com.filo.filemanager.AppAction.OrganiseDownloads) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        }
                    }
                }
            }
        } 
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            val selectedFileItems = remember(state.selectedFiles, state.files, state.recentFiles, state.cleanerData) {
                if (state.selectedFiles.isEmpty()) emptyList()
                else {
                    val allItems = (state.files + state.recentFiles + (state.cleanerData?.let { cd ->
                        cd.documents.files + cd.images.files + cd.videos.files +
                        cd.audio.files + cd.apps.files + cd.archives.files +
                        cd.downloads.files + cd.large.files + cd.duplicates.files + cd.emptyFolders.files
                    } ?: emptyList())).distinctBy { it.id }
                    allItems.filter { it.id in state.selectedFiles }
                }
            }
            val isAllSelectedHidden = selectedFileItems.isNotEmpty() && selectedFileItems.all { it.name.startsWith(".") }

            val selectedFiles = androidx.compose.runtime.remember(state.files, state.selectedFiles) {
                if (state.selectedFiles.isEmpty()) emptyList()
                else state.files.filter { it.id in state.selectedFiles }
            }
            val selectedApks = androidx.compose.runtime.remember(selectedFiles) {
                selectedFiles.filter { it.name.endsWith(".apk", ignoreCase = true) || it.name.endsWith(".apks", ignoreCase = true) }
            }
            val showInstallFab = state.isSelectionMode && selectedApks.isNotEmpty() && selectedApks.size == selectedFiles.size

            var showSingleApkInstallPopup by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            var showBatchApkInstallPopup by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

            val selectionReduced = com.filo.filemanager.ui.expressive.LocalReducedMotion.current
            val selectionVisible = !isModalScreen && state.isSelectionMode && state.selectedFiles.isNotEmpty()
            val hasUnifiedBottomContent = !isModalScreen && (
                !targetLocation.startsWith("category/") ||
                state.clipboardPaths.isNotEmpty() ||
                state.pasteProgress != null ||
                state.organisePendingFiles.isNotEmpty() ||
                archiveProgress is com.filo.filemanager.archive.ArchiveProgress.Running ||
                archiveProgress is com.filo.filemanager.archive.ArchiveProgress.Complete
            )
            val isMiniPlayerVisible = state.currentAudioFile != null && !state.showFullScreenPlayer
            val selectionNeedsNavBarPadding = !hasUnifiedBottomContent && !isMiniPlayerVisible

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                var showDowngradeWarningSingle by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                var showDowngradeWarningBatch by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                var batchSheetMode by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<com.filo.filemanager.ui.InstallMode?>(null) }
                var parsedBatchApks by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<List<com.filo.filemanager.ui.ParsedApkItem>?>(null) }

                androidx.compose.runtime.LaunchedEffect(selectedApks, showBatchApkInstallPopup) {
                    if (selectedApks.size > 1 && showBatchApkInstallPopup) {
                        parsedBatchApks = null
                        val results = mutableListOf<com.filo.filemanager.ui.ParsedApkItem>()
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val pm = context.packageManager
                            for (apk in selectedApks) {
                                if (apk.path.startsWith("/")) {
                                    val pi = pm.getPackageArchiveInfo(apk.path, android.content.pm.PackageManager.GET_ACTIVITIES)
                                    if (pi != null) {
                                        pi.applicationInfo?.sourceDir = apk.path
                                        pi.applicationInfo?.publicSourceDir = apk.path
                                        val label = pi.applicationInfo?.loadLabel(pm)?.toString() ?: apk.name
                                        val vName = pi.versionName ?: "Unknown"
                                        
                                        var isDowngrade = false
                                        var installedVName: String? = null
                                        var installedVCode: Long? = null
                                        try {
                                            val installed = pm.getPackageInfo(pi.packageName, 0)
                                            installedVName = installed.versionName
                                            installedVCode = installed.longVersionCode
                                            if (pi.longVersionCode < installed.longVersionCode) {
                                                isDowngrade = true
                                            }
                                        } catch (e: Exception) {}
                                        
                                        results.add(com.filo.filemanager.ui.ParsedApkItem(apk, label, vName, pi.longVersionCode, isDowngrade, installedVName, installedVCode))
                                    } else {
                                        results.add(com.filo.filemanager.ui.ParsedApkItem(apk, apk.name, "Unknown", 0L, false, null, null))
                                    }
                                } else {
                                    results.add(com.filo.filemanager.ui.ParsedApkItem(apk, apk.name, "Unknown", 0L, false, null, null))
                                }
                            }
                        }
                        parsedBatchApks = results
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = showSingleApkInstallPopup && showInstallFab && selectedApks.size == 1,
                    enter = androidx.compose.animation.scaleIn(
                        initialScale = 0.9f, 
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f), 
                        animationSpec = androidx.compose.animation.core.tween(120)
                    ) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)),
                    exit = androidx.compose.animation.scaleOut(
                        targetScale = 0.9f, 
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f), 
                        animationSpec = androidx.compose.animation.core.tween(120)
                    ) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))
                ) {
                    val singleApk = selectedApks.firstOrNull() ?: return@AnimatedVisibility
                    var apkInfo by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<android.content.pm.PackageInfo?>(null) }
                    var installedInfo by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<android.content.pm.PackageInfo?>(null) }
                    var hasLoaded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    
                    androidx.compose.runtime.LaunchedEffect(singleApk) {
                        hasLoaded = false
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            if (singleApk.path.startsWith("/")) {
                                val pm = context.packageManager
                                val pi = pm.getPackageArchiveInfo(singleApk.path, android.content.pm.PackageManager.GET_ACTIVITIES)
                                if (pi != null) {
                                    pi.applicationInfo?.sourceDir = singleApk.path
                                    pi.applicationInfo?.publicSourceDir = singleApk.path
                                    apkInfo = pi
                                    try {
                                        installedInfo = pm.getPackageInfo(pi.packageName, 0)
                                    } catch (e: Exception) {
                                        installedInfo = null
                                    }
                                }
                            }
                        }
                        hasLoaded = true
                    }
                    
                    if (!hasLoaded) {
                        Box(modifier = Modifier.padding(bottom = 8.dp).size(56.dp), contentAlignment = Alignment.Center) {
                            ExpressiveCircularLoader(size = 28.dp, strokeWidth = 3.dp, color = ExpressiveTheme.colors.accent)
                        }
                    } else {
                        val pm = context.packageManager
                        val appLabel = apkInfo?.applicationInfo?.loadLabel(pm)?.toString() ?: singleApk.name
                        val modes = com.filo.filemanager.ui.evaluateInstallModes(
                            selectedApk = if (apkInfo != null) com.filo.filemanager.ui.ApkVersionInfo(apkInfo!!.packageName, apkInfo!!.longVersionCode, apkInfo!!.versionName ?: "Unknown") else com.filo.filemanager.ui.ApkVersionInfo("", 0, "Unknown"),
                            installedApp = if (installedInfo != null) com.filo.filemanager.ui.ApkVersionInfo(installedInfo!!.packageName, installedInfo!!.longVersionCode, installedInfo!!.versionName ?: "Unknown") else null,
                            shizukuConnected = state.hasShizuku
                        )
                        
                        val vText = if (apkInfo != null) {
                            if (installedInfo != null) "${installedInfo!!.versionName ?: "Unknown"} (${installedInfo!!.longVersionCode}) -> ${apkInfo!!.versionName ?: "Unknown"} (${apkInfo!!.longVersionCode})" else "${apkInfo!!.versionName ?: "Unknown"} (${apkInfo!!.longVersionCode})"
                        } else {
                            "Unknown Version"
                        }
                        
                        com.filo.filemanager.ui.SingleApkInstallPopup(
                            appName = appLabel,
                            versionText = vText,
                            modes = modes,
                            onNormalInstall = { 
                                showSingleApkInstallPopup = false
                                handleFileOpen(singleApk, context, state, focusManager, onAction)
                            },
                            onDowngradeInstall = {
                                showSingleApkInstallPopup = false
                                showDowngradeWarningSingle = true
                            },
                            onSilentInstall = {
                                showSingleApkInstallPopup = false
                                onAction(com.filo.filemanager.AppAction.SilentInstallApk(singleApk.path, downgrade = false))
                            },
                            modifier = Modifier.padding(bottom = 8.dp, end = 16.dp),
                            cornerRoundness = state.cornerRoundness
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = showBatchApkInstallPopup && showInstallFab && selectedApks.size > 1,
                    enter = androidx.compose.animation.scaleIn(
                        initialScale = 0.9f, 
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f), 
                        animationSpec = androidx.compose.animation.core.tween(120)
                    ) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)),
                    exit = androidx.compose.animation.scaleOut(
                        targetScale = 0.9f, 
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f), 
                        animationSpec = androidx.compose.animation.core.tween(120)
                    ) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))
                ) {
                    val parsed = parsedBatchApks
                    if (parsed == null) {
                        Box(modifier = Modifier.padding(bottom = 8.dp, end = 16.dp).size(56.dp), contentAlignment = Alignment.Center) {
                            ExpressiveCircularLoader(size = 28.dp, strokeWidth = 3.dp, color = ExpressiveTheme.colors.accent)
                        }
                    } else {
                        val normalCount = parsed.count { !it.isDowngrade }
                        val downgradeCount = parsed.count { it.isDowngrade }
                        
                        com.filo.filemanager.ui.BatchApkInstallPopup(
                            selectedCount = parsed.size,
                            normalPillText = "$normalCount apps",
                            normalPillIsCoral = normalCount < parsed.size,
                            downgradePillText = "$downgradeCount apps",
                            downgradePillIsCoral = downgradeCount == 0,
                            silentPillText = "$normalCount apps",
                            silentPillIsCoral = normalCount < parsed.size,
                            isShizukuConnected = state.hasShizuku,
                            onNormalClick = {
                                showBatchApkInstallPopup = false
                                batchSheetMode = com.filo.filemanager.ui.InstallMode.NORMAL
                            },
                            onDowngradeClick = {
                                showBatchApkInstallPopup = false
                                batchSheetMode = com.filo.filemanager.ui.InstallMode.DOWNGRADE
                            },
                            onSilentClick = {
                                showBatchApkInstallPopup = false
                                batchSheetMode = com.filo.filemanager.ui.InstallMode.SILENT
                            },
                            modifier = Modifier.padding(bottom = 8.dp, end = 16.dp),
                            cornerRoundness = state.cornerRoundness
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = selectionVisible,
                    enter = if (selectionReduced) {
                        androidx.compose.animation.fadeIn(androidx.compose.animation.core.snap())
                    } else {
                        androidx.compose.animation.slideInVertically(
                            animationSpec = tween(
                                durationMillis = 220,
                                easing = ExpressiveMotion.SmoothEasing
                            )
                        ) { it } + androidx.compose.animation.fadeIn(
                            animationSpec = tween(
                                durationMillis = 200,
                                easing = ExpressiveMotion.SmoothEasing
                            )
                        )
                    },
                    exit = if (selectionReduced) {
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.snap())
                    } else {
                        androidx.compose.animation.slideOutVertically(
                            animationSpec = tween(
                                durationMillis = 190,
                                easing = ExpressiveMotion.EmphasizedEasing
                            )
                        ) { it } + androidx.compose.animation.fadeOut(
                            animationSpec = tween(
                                durationMillis = 175,
                                easing = ExpressiveMotion.EmphasizedEasing
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (selectionNeedsNavBarPadding) {
                                Modifier.navigationBarsPadding().padding(bottom = 10.dp)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    ExpressiveSelectionBar(
                        selectedCount = state.selectedFiles.size,
                        selectedItems = selectedFileItems,
                        onClearSelection = {
                            haptics.tap()
                            onAction(AppAction.ClearSelection)
                        },
                        onSelectAll = {
                            haptics.tap()
                            onAction(AppAction.SelectAll())
                        },
                        onSelectNone = {
                            haptics.tap()
                            onAction(AppAction.SelectNone)
                        },
                        onBatchRename = {
                            haptics.tap()
                            onAction(AppAction.SetShowBatchRenameDialog(true))
                        },
                        onRenameSingle = { path, newName ->
                            onAction(AppAction.RenameFile(path, newName))
                        },
                        onBatchRenameSubmit = { baseName, extension, padding, startNumber, isPrefix, style ->
                            onAction(AppAction.BatchRenameFiles(baseName, extension, padding, startNumber, isPrefix, style))
                        },
                        isRecycleBinEnabled = state.isRecycleBinEnabled,
                        isDriveLocation = state.location == "drive" || state.location.startsWith("drive_id:"),
                        onShare = {
                            haptics.tap()
                            val uris = selectedFileItems.mapNotNull { item ->
                                runCatching {
                                    if (item.path.startsWith("content://")) {
                                        android.net.Uri.parse(item.path)
                                    } else {
                                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(item.path))
                                    }
                                }.getOrNull()
                            }
                            if (uris.size == 1) {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "*/*"
                                    putExtra(Intent.EXTRA_STREAM, uris.first())
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share file"))
                            } else if (uris.size > 1) {
                                val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                    type = "*/*"
                                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share files"))
                            }
                        },
                        onCopy = {
                            haptics.tap()
                            onAction(AppAction.SetClipboard("copy"))
                        },
                        onCut = {
                            haptics.tap()
                            onAction(AppAction.SetClipboard("cut"))
                        },
                        onPaste = if (state.clipboardPaths.isNotEmpty()) {
                            {
                                haptics.tap()
                                capturedTargetFolderName = state.currentFolderName ?: "Current Folder"
                                onAction(AppAction.PasteClipboard(state.location))
                                onAction(AppAction.ClearSelection)
                            }
                        } else null,
                        onDelete = {
                            haptics.delete()
                            onAction(AppAction.DeleteSelectedFiles)
                        },
                        onMoveToVault = {
                            haptics.tap()
                            onAction(AppAction.MoveSelectedToVault)
                        },
                        onInstallApks = if (showInstallFab) {
                            {
                                haptics.tap()
                                if (selectedApks.size == 1) {
                                    showSingleApkInstallPopup = !showSingleApkInstallPopup
                                    showBatchApkInstallPopup = false
                                } else {
                                    showBatchApkInstallPopup = !showBatchApkInstallPopup
                                    showSingleApkInstallPopup = false
                                }
                            }
                        } else null,
                        isSingleApk = selectedApks.size == 1,
                        onExportImagesAsPdf = if (selectedFileItems.isNotEmpty() && selectedFileItems.all { it.type == "image" && it.path.startsWith("/") }) {
                            {
                                haptics.tap()
                                exportImagesTargetFiles = selectedFileItems
                            }
                        } else null
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = state.currentAudioFile != null && !state.showFullScreenPlayer,
                    enter = if (selectionReduced) {
                        fadeIn(androidx.compose.animation.core.snap())
                    } else {
                        slideInVertically(
                            animationSpec = tween(220, easing = ExpressiveMotion.SmoothEasing),
                            initialOffsetY = { it }
                        ) + fadeIn(tween(200, easing = ExpressiveMotion.SmoothEasing))
                    },
                    exit = if (selectionReduced) {
                        fadeOut(androidx.compose.animation.core.snap())
                    } else {
                        slideOutVertically(
                            animationSpec = tween(190, easing = ExpressiveMotion.EmphasizedEasing),
                            targetOffsetY = { it }
                        ) + fadeOut(tween(175, easing = ExpressiveMotion.EmphasizedEasing))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .then(
                            if (targetLocation.startsWith("category/") && state.clipboardPaths.isEmpty() && state.pasteProgress == null) {
                                Modifier.navigationBarsPadding().padding(bottom = 14.dp)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    MiniMusicPlayer(
                        state = state,
                        onAction = onAction
                    )
                }


                if (showDowngradeWarningSingle) {
                    val colors = ExpressiveTheme.colors
                    val (roseBg, roseFg) = orionTonal(ExpressiveTokens.OrionRose)
                    AlertDialog(
                        onDismissRequest = { showDowngradeWarningSingle = false },
                        shape = RoundedCornerShape(28.dp),
                        containerColor = colors.container,
                        title = {
                            Text(
                                "Downgrade Warning",
                                fontFamily = LocalAppFont.current,
                                fontWeight = FontWeight.SemiBold,
                                color = roseFg
                            )
                        },
                        text = {
                            Text(
                                "Android OS strictly forbids downgrading most apps to prevent security vulnerabilities.\n\nTo install this older version, the currently installed app MUST be completely uninstalled first, WHICH WILL PERMANENTLY DELETE ALL ITS DATA.\n\nWould you like to proceed with a clean downgrade (wipes data)?",
                                fontFamily = LocalAppFont.current,
                                color = colors.muted
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showDowngradeWarningSingle = false
                                    onAction(com.filo.filemanager.AppAction.SilentInstallApk(selectedApks.first().path, downgrade = true, forceUninstall = true))
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = roseBg, contentColor = roseFg)
                            ) {
                                Text("Wipe Data & Downgrade", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                showDowngradeWarningSingle = false
                                onAction(com.filo.filemanager.AppAction.SilentInstallApk(selectedApks.first().path, downgrade = true, forceUninstall = false))
                            }) {
                                Text("Try Keeping Data (May Fail)", fontFamily = LocalAppFont.current, color = colors.muted)
                            }
                        }
                    )
                }

                if (showDowngradeWarningBatch) {
                    val colors = ExpressiveTheme.colors
                    val (roseBg, roseFg) = orionTonal(ExpressiveTokens.OrionRose)
                    AlertDialog(
                        onDismissRequest = { showDowngradeWarningBatch = false },
                        shape = RoundedCornerShape(28.dp),
                        containerColor = colors.container,
                        title = {
                            Text(
                                "Batch Downgrade Warning",
                                fontFamily = LocalAppFont.current,
                                fontWeight = FontWeight.SemiBold,
                                color = roseFg
                            )
                        },
                        text = {
                            Text(
                                "Android OS strictly forbids downgrading most apps. To install older versions, the currently installed apps MUST be completely uninstalled first, WHICH WILL PERMANENTLY DELETE ALL THEIR DATA.\n\nWould you like to proceed with a clean downgrade for all selected apps (wipes data)?",
                                fontFamily = LocalAppFont.current,
                                color = colors.muted
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showDowngradeWarningBatch = false
                                    val filteredApks = parsedBatchApks?.filter { it.isDowngrade } ?: emptyList()
                                    onAction(com.filo.filemanager.AppAction.BatchInstallApks(filteredApks.map { it.file.path }, downgrade = true, silent = true, forceUninstall = true))
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = roseBg, contentColor = roseFg)
                            ) {
                                Text("Wipe Data & Downgrade", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                showDowngradeWarningBatch = false
                                val filteredApks = parsedBatchApks?.filter { it.isDowngrade } ?: emptyList()
                                onAction(com.filo.filemanager.AppAction.BatchInstallApks(filteredApks.map { it.file.path }, downgrade = true, silent = true, forceUninstall = false))
                            }) {
                                Text("Try Keeping Data (May Fail)", fontFamily = LocalAppFont.current, color = colors.muted)
                            }
                        }
                    )
                }

                if (batchSheetMode != null) {
                    val filteredApks = parsedBatchApks?.filter {
                        when (batchSheetMode) {
                            com.filo.filemanager.ui.InstallMode.NORMAL -> !it.isDowngrade
                            com.filo.filemanager.ui.InstallMode.SILENT -> !it.isDowngrade
                            com.filo.filemanager.ui.InstallMode.DOWNGRADE -> it.isDowngrade
                            else -> true
                        }
                    } ?: emptyList()
                    
                    val batchApks = filteredApks.map { parsedApk ->
                        val vTransition = if (parsedApk.installedVersionName != null) "${parsedApk.installedVersionName} (${parsedApk.installedVersionCode}) -> ${parsedApk.versionName} (${parsedApk.versionCode})" else "${parsedApk.versionName} (${parsedApk.versionCode})"
                        com.filo.filemanager.ui.BatchApkItem(
                            name = parsedApk.appName,
                            initial = parsedApk.appName.take(1).uppercase(),
                            versionTransition = vTransition,
                            note = null,
                            isNoteWarning = false,
                            overrideMode = null
                        )
                    }
                    com.filo.filemanager.ui.BatchInstallSheet(
                        fileCount = batchApks.size,
                        selectedMode = batchSheetMode!!,
                        apks = batchApks,
                        isShizukuConnected = state.hasShizuku,
                        cornerRoundness = state.cornerRoundness,
                        onRemove = { /* implement remove later */ },
                        onCancel = { batchSheetMode = null },
                        onInstall = {
                            val mode = batchSheetMode
                            batchSheetMode = null
                            if (mode == com.filo.filemanager.ui.InstallMode.DOWNGRADE) {
                                showDowngradeWarningBatch = true
                            } else {
                                val isSilent = mode == com.filo.filemanager.ui.InstallMode.SILENT
                                onAction(com.filo.filemanager.AppAction.BatchInstallApks(filteredApks.map { it.file.path }, downgrade = false, silent = isSilent))
                            }
                        }
                    )
                }

                if (!isModalScreen) {
                    UnifiedBottomPill(
                        state = state,
                        archiveProgress = archiveProgress,
                        onCancelExtract = { archiveViewModel.cancelExtraction() },
                        onAction = onAction,
                        capturedTargetFolderName = capturedTargetFolderName,
                        onCaptureTargetFolder = { capturedTargetFolderName = it },
                        showNavDock = !targetLocation.startsWith("category/"),
                        modifier = Modifier.fillMaxWidth(),
                        filoNavContent = {
                            val activeTab = when {
                                state.location == "send" -> ExpressiveTab.SEND
                                state.location == "home" -> ExpressiveTab.HOME
                                else -> ExpressiveTab.BROWSE
                            }
                            ExpressiveNavShell(
                                activeTab = activeTab,
                                onTabSelected = { tab ->
                                    haptics.tap()
                                    when (tab) {
                                        ExpressiveTab.HOME -> {
                                            com.filo.filemanager.ui.TabSwitchLatencyTracker.onActionDispatched("home")
                                            onAction(AppAction.SelectNavTab(com.filo.filemanager.NavTab.HOME))
                                        }
                                        ExpressiveTab.BROWSE -> {
                                            val defaultBrowse = android.os.Environment.getExternalStorageDirectory().absolutePath
                                            val targetStorageId = com.filo.filemanager.getStorageIdForLocation(state.location, state.sdCardPath, state.externalVolumes)
                                            val browseTarget = state.storageStates[targetStorageId]?.lastLocation
                                                ?: state.lastBrowseLocation.ifEmpty { defaultBrowse }
                                            com.filo.filemanager.ui.TabSwitchLatencyTracker.onActionDispatched(browseTarget)
                                            onAction(AppAction.SetLocation(browseTarget))
                                        }
                                        ExpressiveTab.SEND -> {
                                            com.filo.filemanager.ui.TabSwitchLatencyTracker.onActionDispatched("send")
                                            if (state.isSelectionMode && state.selectedFiles.isNotEmpty()) {
                                                val selectedItems = state.selectedFiles.mapNotNull { id -> state.files.find { it.id == id } }
                                                onAction(AppAction.NearbyShareAction.StageFiles(selectedItems))
                                                onAction(AppAction.ClearSelection)
                                            }
                                            onAction(AppAction.SetLocation("send"))
                                        }
                                    }
                                },
                                onFabClick = {
                                    haptics.tap()
                                    pillNavExpanded = true
                                },
                                isSelectionMode = false,
                                selectedCount = state.selectedFiles.size,
                                onClearSelection = { onAction(AppAction.ClearSelection) },
                                onCopy = { onAction(AppAction.SetClipboard("copy")) },
                                onMove = { onAction(AppAction.SetClipboard("cut")) },
                                onShare = {
                                    haptics.tap()
                                    val uris = state.selectedFiles.mapNotNull { id ->
                                        state.files.find { it.id == id }?.path?.let { p ->
                                            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", java.io.File(p))
                                        }
                                    }
                                    if (uris.isNotEmpty()) {
                                        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "*/*"
                                            putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, ArrayList(uris))
                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(sendIntent, "Share files"))
                                    }
                                },
                                onDelete = {
                                    haptics.tap()
                                    showDeleteConfirm = true
                                },
                                onSelectAll = { onAction(AppAction.SelectAll()) },
                                onMoveToVault = {
                                    haptics.tap()
                                    onAction(AppAction.MoveSelectedToVault)
                                },
                                isFabExpanded = pillNavExpanded
                            )

                            if (pillNavExpanded) {
                                CreateBottomSheet(
                                    onDismissRequest = { pillNavExpanded = false },
                                    onNewFolder = { showCreateFolderDialog = true },
                                    onNewFile = { showCreateFileDialog = true },
                                    onReceive = { onAction(AppAction.SetLocation("send")) }
                                )
                            }
                        }
                    )
                }

                if (showCreateFolderDialog) {
                    val colors = ExpressiveTheme.colors
                    var folderName by remember { mutableStateOf("") }
                    GradientAlertDialog(
                        onDismissRequest = { showCreateFolderDialog = false },
                        title = {
                            Text(
                                "New folder",
                                fontFamily = LocalAppFont.current,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text
                            )
                        },
                        text = {
                            OutlinedTextField(
                                value = folderName,
                                onValueChange = { folderName = it },
                                label = { Text(stringResource(R.string.folder_name_label)) },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = colors.line.copy(alpha = 0.5f),
                                    focusedTextColor = colors.text,
                                    unfocusedTextColor = colors.text,
                                    focusedLabelColor = colors.accent,
                                    unfocusedLabelColor = colors.muted
                                )
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    if (folderName.isNotBlank()) {
                                        onAction(AppAction.CreateFolder(folderName))
                                    }
                                    showCreateFolderDialog = false
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                            ) {
                                Text(stringResource(R.string.save_action), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { haptics.tap(); showCreateFolderDialog = false }) {
                                Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
                            }
                        },
                        containerColor = colors.container,
                        shape = RoundedCornerShape(28.dp)
                    )
                }

                if (showCreateFileDialog) {
                    val colors = ExpressiveTheme.colors
                    var fileName by remember { mutableStateOf("") }
                    GradientAlertDialog(
                        onDismissRequest = { showCreateFileDialog = false },
                        title = {
                            Text(
                                "New file",
                                fontFamily = LocalAppFont.current,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text
                            )
                        },
                        text = {
                            OutlinedTextField(
                                value = fileName,
                                onValueChange = { fileName = it },
                                label = { Text(stringResource(R.string.file_name_label)) },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = colors.line.copy(alpha = 0.5f),
                                    focusedTextColor = colors.text,
                                    unfocusedTextColor = colors.text,
                                    focusedLabelColor = colors.accent,
                                    unfocusedLabelColor = colors.muted
                                )
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    if (fileName.isNotBlank()) {
                                        onAction(AppAction.CreateFile(fileName))
                                    }
                                    showCreateFileDialog = false
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                            ) {
                                Text(stringResource(R.string.save_action), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { haptics.tap(); showCreateFileDialog = false }) {
                                Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
                            }
                        },
                        containerColor = colors.container,
                        shape = RoundedCornerShape(28.dp)
                    )
                }

            }
        }
        
        androidx.compose.animation.AnimatedVisibility(
            visible = state.showFullScreenPlayer,
            enter = if (LocalReducedMotion.current) {
                fadeIn(androidx.compose.animation.core.snap())
            } else {
                slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = tween(260, easing = ExpressiveMotion.SmoothEasing)
                ) + fadeIn(tween(220, easing = ExpressiveMotion.SmoothEasing))
            },
            exit = if (LocalReducedMotion.current) {
                fadeOut(androidx.compose.animation.core.snap())
            } else {
                slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(220, easing = ExpressiveMotion.EmphasizedEasing)
                ) + fadeOut(tween(190, easing = ExpressiveMotion.EmphasizedEasing))
            }
        ) {
            FullScreenMusicPlayer(state = state, onAction = onAction)
        }
        
        if (showDeleteConfirm) {
            val isDrive = state.location == "drive"
            val targetFile = fileToDelete
            
            val allAvailableFiles = remember(state.files, state.cleanerData) {
                (state.files + (state.cleanerData?.let { cd ->
                    cd.documents.files + cd.images.files + cd.videos.files + 
                    cd.audio.files + cd.apps.files + cd.archives.files + 
                    cd.downloads.files + cd.large.files + cd.duplicates.files
                } ?: emptyList())).distinctBy { it.id }
            }
            
            val selectedFilesList = remember(state.selectedFiles, allAvailableFiles, targetFile) {
                if (targetFile != null) {
                    listOf(targetFile)
                } else {
                    state.selectedFiles.mapNotNull { id -> allAvailableFiles.find { it.id == id } }
                }
            }
            
            val titleText = when {
                targetFile != null -> "Delete \"${targetFile.name}\"?"
                selectedFilesList.size == 1 -> "Delete \"${selectedFilesList.first().name}\"?"
                state.selectedFiles.size == 1 -> "Delete selected item?"
                state.selectedFiles.size > 1 -> "Delete ${state.selectedFiles.size} items?"
                selectedFilesList.size > 1 -> "Delete ${selectedFilesList.size} items?"
                else -> "Delete selected items?"
            }
            
            val warningText = if (isDrive) {
                "Deleting is irreversible proceed"
            } else if (state.isRecycleBinEnabled) {
                "Files will be moved to Trash."
            } else {
                "This action cannot be undone."
            }

            ExpressiveConfirmationSheet(
                title = titleText,
                subtitle = warningText,
                confirmLabel = stringResource(R.string.delete_action),
                cancelLabel = stringResource(R.string.cancel),
                onConfirm = {
                    haptics.delete()
                    if (targetFile != null) {
                        onAction(AppAction.ClearSelection)
                        onAction(AppAction.ToggleSelection(targetFile.id))
                        onAction(AppAction.DeleteSelectedFiles)
                        fileToDelete = null
                    } else {
                        onAction(AppAction.DeleteSelectedFiles)
                    }
                    showDeleteConfirm = false
                },
                onDismissRequest = { 
                    haptics.tap()
                    showDeleteConfirm = false 
                    fileToDelete = null
                }
            )
        }

        if (extractTargetFile != null) {
            if (!isExtracting) {
                FolderPickerDialog(
                    onDismiss = { extractTargetFile = null },
                    onFolderSelected = { path ->
                        isExtracting = true
                        onAction(AppAction.ExtractZip(extractTargetFile!!.path, path))
                    },
                    cornerRoundness = state.cornerRoundness
                )
            } else {
                val progress = state.extractProgress
                if (progress == null) {
                    isExtracting = false
                    extractTargetFile = null
                } else {
                    val colors = ExpressiveTheme.colors
                    GradientAlertDialog(
                        onDismissRequest = {},
                        title = {
                            Text(
                                "Extracting archive",
                                fontFamily = LocalAppFont.current,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text
                            )
                        },
                        text = {
                            Column {
                                Text(
                                    stringResource(R.string.extracting_file, extractTargetFile!!.name),
                                    fontFamily = LocalAppFont.current,
                                    color = colors.text
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                    color = colors.accent,
                                    trackColor = colors.insetCard
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    stringResource(R.string.extraction_progress_percent, (progress * 100).toInt()),
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 13.sp,
                                    color = colors.muted
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = { onAction(AppAction.ToggleExtractPause) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                            ) {
                                Text(if (state.isExtractPaused) "Resume" else "Pause", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { onAction(AppAction.CancelExtract) }) {
                                Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
                            }
                        },
                        containerColor = colors.container,
                        shape = RoundedCornerShape(28.dp)
                    )
                }
            }
        }

        if (viewingArchive != null) {
            com.filo.filemanager.ui.ArchiveViewerDialog(
                archiveFile = viewingArchive!!,
                onDismiss = { viewingArchive = null },
                onExtractRequest = {
                    fileForSafExtraction = viewingArchive
                    safExtractLauncher.launch(null)
                    viewingArchive = null
                }
            )
        }
        
        if (showArchiveOptionsFor != null) {
            val file = showArchiveOptionsFor!!
            var isRar by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(file.name.lowercase().endsWith(".rar")) }
            androidx.compose.runtime.LaunchedEffect(file.path) {
                val sourceUri = if (file.path.startsWith("content://")) android.net.Uri.parse(file.path) else android.net.Uri.fromFile(File(file.path))
                isRar = archiveViewModel.detectIsRar(sourceUri)
            }
            com.filo.filemanager.ui.ArchiveExtractDialog(
                cornerRoundness = state.cornerRoundness,
                archiveName = file.name,
                itemCount = file.size,
                isRar = isRar,
                onExtractHere = {
                    val sourceUri = if (file.path.startsWith("content://")) android.net.Uri.parse(file.path) else android.net.Uri.fromFile(File(file.path))
                    if (file.path.startsWith("content://")) {
                        fileForSafExtraction = file
                        safExtractLauncher.launch(null)
                    } else {
                        val destUri = android.net.Uri.fromFile(File(file.path).parentFile)
                        archiveViewModel.extract(sourceUri, destUri)
                    }
                    showArchiveOptionsFor = null
                },
                onExtractTo = {
                    fileForSafExtraction = file
                    safExtractLauncher.launch(null)
                },
                onViewContents = {
                    viewingArchive = file
                    showArchiveOptionsFor = null
                },
                onDelete = {
                    onAction(AppAction.ClearSelection)
                    onAction(AppAction.ToggleSelection(file.id))
                    onAction(AppAction.DeleteSelectedFiles)
                    showArchiveOptionsFor = null
                },
                onDismiss = { showArchiveOptionsFor = null }
            )
        }

        val progressState = archiveProgress
        if (progressState is com.filo.filemanager.archive.ArchiveProgress.Complete) {
            androidx.compose.runtime.LaunchedEffect(progressState) {
                kotlinx.coroutines.delay(1500)
                archiveViewModel.resetState()
                onAction(AppAction.Reload)
            }
        } else if (progressState is com.filo.filemanager.archive.ArchiveProgress.NeedsPassword) {
            com.filo.filemanager.ui.ArchivePasswordDialog(
                cornerRoundness = state.cornerRoundness,
                archiveName = "Encrypted Archive",
                attemptFailed = progressState.attemptFailed,
                onSubmit = { password -> archiveViewModel.submitPassword(password) },
                onDismiss = { archiveViewModel.cancelExtraction() }
            )
        } else if (progressState is com.filo.filemanager.archive.ArchiveProgress.Failed) {
            com.filo.filemanager.ui.ArchiveFailedDialog(
                cornerRoundness = state.cornerRoundness,
                archiveName = "Extraction Error",
                reason = progressState.reason,
                onDismiss = { archiveViewModel.resetState() }
            )
        }
        
        val extractResultPath = state.extractResultPath
        if (extractResultPath != null) {
            val colors = ExpressiveTheme.colors
            GradientAlertDialog(
                onDismissRequest = { onAction(AppAction.ClearExtractResult) },
                title = {
                    Text(
                        "Extraction complete",
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                },
                text = {
                    Text(
                        stringResource(R.string.extract_open_prompt),
                        fontFamily = LocalAppFont.current,
                        color = colors.muted
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onAction(AppAction.ClearExtractResult)
                            onAction(AppAction.SetLocation(extractResultPath))
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                    ) {
                        Text(stringResource(R.string.open_action), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { onAction(AppAction.ClearExtractResult) }) {
                        Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
                    }
                },
                containerColor = colors.container,
                shape = RoundedCornerShape(28.dp)
            )
        }
        
        if (infoDialogFile != null) {
            val targetFile = infoDialogFile!!
            var showRenameForThisFile by remember { mutableStateOf(false) }
            var renameText by remember { mutableStateOf(targetFile.name) }

            if (showRenameForThisFile) {
                val colors = ExpressiveTheme.colors
                GradientAlertDialog(
                    onDismissRequest = { showRenameForThisFile = false },
                    title = {
                        Text(
                            "Rename",
                            fontFamily = LocalAppFont.current,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text
                        )
                    },
                    text = {
                        OutlinedTextField(
                            value = renameText,
                            onValueChange = { renameText = it },
                            label = { Text("New name") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.line.copy(alpha = 0.5f),
                                focusedTextColor = colors.text,
                                unfocusedTextColor = colors.text,
                                focusedLabelColor = colors.accent,
                                unfocusedLabelColor = colors.muted
                            )
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (renameText.isNotBlank()) {
                                    onAction(AppAction.RenameFile(targetFile.path, renameText.trim()))
                                }
                                showRenameForThisFile = false
                                infoDialogFile = null
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                        ) {
                            Text(stringResource(R.string.save_action), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showRenameForThisFile = false }) {
                            Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
                        }
                    },
                    containerColor = colors.container,
                    shape = RoundedCornerShape(28.dp)
                )
            }

            FileInfoBottomSheet(
                file = targetFile,
                fileDetails = fileDetails,
                onDismissRequest = { infoDialogFile = null },
                onShare = {
                    haptics.tap()
                    infoDialogFile = null
                    val uri = if (targetFile.path.startsWith("content://")) {
                        android.net.Uri.parse(targetFile.path)
                    } else {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(targetFile.path))
                    }
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "*/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share ${targetFile.name}"))
                },
                onRename = {
                    haptics.tap()
                    renameText = targetFile.name
                    showRenameForThisFile = true
                },
                onToggleHide = {
                    haptics.tap()
                    infoDialogFile = null
                    val isUnhide = targetFile.name.startsWith(".")
                    if (!isUnhide && !state.hasSeenHideWarning) {
                        pendingHideFiles = listOf(targetFile)
                        showFirstTimeHideWarning = true
                    } else {
                        onAction(AppAction.ToggleHideFiles(listOf(targetFile)))
                    }
                },
                onDelete = {
                    haptics.tap()
                    fileToDelete = targetFile
                    infoDialogFile = null
                    showDeleteConfirm = true
                },
                onOpenWith = if (targetFile.type != "folder") {
                    {
                        haptics.tap()
                        infoDialogFile = null
                        openFileInExternalApp(
                            context = context,
                            file = targetFile,
                            defaultMime = getMimeTypeForFile(targetFile.name),
                            onShowToast = { msg -> onAction(AppAction.ShowToast(msg)) }
                        )
                    }
                } else null,
                isPinned = state.homeShortcuts.any { it.path == targetFile.path },
                onTogglePin = {
                    haptics.tap()
                    infoDialogFile = null
                    val shortcut = com.filo.filemanager.buildHomeShortcut(targetFile)
                    onAction(
                        AppAction.ToggleHomeShortcut(
                            path = shortcut.path,
                            name = shortcut.name,
                            kind = shortcut.kind,
                            isFolder = shortcut.isFolder,
                            subtitle = shortcut.subtitle
                        )
                    )
                },
                onExport = if (targetFile.path.startsWith("/") && (targetFile.name.endsWith(".pdf", true) || targetFile.type == "image")) {
                    {
                        haptics.tap()
                        infoDialogFile = null
                        if (targetFile.name.endsWith(".pdf", true)) {
                            exportPdfTargetFile = targetFile
                        } else {
                            exportImagesTargetFiles = listOf(targetFile)
                        }
                    }
                } else null
            )
        }

        if (exportPdfTargetFile != null) {
            PdfExportBottomSheet(
                fileItem = exportPdfTargetFile!!,
                externalRenderer = null,
                currentPage = null,
                onDismiss = { exportPdfTargetFile = null },
                onFeedback = { msg -> onAction(AppAction.ShowToast(msg)) }
            )
        }

        if (exportImagesTargetFiles.isNotEmpty()) {
            ImageExportBottomSheet(
                files = exportImagesTargetFiles,
                onDismiss = { exportImagesTargetFiles = emptyList() },
                onFeedback = { msg -> onAction(AppAction.ShowToast(msg)) }
            )
        }

        if (state.isDownloading) {
            val colors = ExpressiveTheme.colors
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = colors.container,
                    border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        ExpressiveCircularLoader(size = 38.dp, strokeWidth = 3.dp, color = colors.accent)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.downloading_file),
                            fontFamily = LocalAppFont.current,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text
                        )
                    }
                }
            }
        }

        if (state.incomingNearbyRequest != null) {
            val req = state.incomingNearbyRequest
            com.filo.filemanager.ui.expressive.IncomingTransferBottomSheet(
                request = req,
                onAccept = {
                    onAction(com.filo.filemanager.AppAction.NearbyShareAction.AcceptIncoming(req.sessionId))
                },
                onDecline = {
                    onAction(com.filo.filemanager.AppAction.NearbyShareAction.DeclineIncoming(req.sessionId))
                }
            )
        }

        if (state.receivedFilesPrompt != null) {
            val prompt = state.receivedFilesPrompt
            com.filo.filemanager.ui.expressive.ReceivedFilesBottomSheet(
                prompt = prompt,
                onOpen = { fileItem ->
                    onAction(com.filo.filemanager.AppAction.NearbyShareAction.DismissReceivedFilesPrompt)
                    handleFileOpen(fileItem, context, state, focusManager, onAction)
                },
                onOpenFolder = { folderPath ->
                    onAction(com.filo.filemanager.AppAction.NearbyShareAction.DismissReceivedFilesPrompt)
                    onAction(com.filo.filemanager.AppAction.NavTabTapped("browse"))
                    onAction(com.filo.filemanager.AppAction.SetLocation(folderPath, "FILOReceived"))
                },
                onDismiss = {
                    onAction(com.filo.filemanager.AppAction.NearbyShareAction.DismissReceivedFilesPrompt)
                }
            )
        }

        if (state.incomingSharePrompt != null) {
            val prompt = state.incomingSharePrompt
            com.filo.filemanager.ui.expressive.SaveToFiloSheet(
                prompt = prompt,
                onSave = { destinationPath ->
                    onAction(com.filo.filemanager.AppAction.SaveIncomingShare(destinationPath))
                },
                onDismiss = {
                    onAction(com.filo.filemanager.AppAction.DismissIncomingShare)
                }
            )
        }

        if (showFirstTimeHideWarning) {
            val colors = ExpressiveTheme.colors
            GradientAlertDialog(
                onDismissRequest = {
                    showFirstTimeHideWarning = false
                    pendingHideFiles = emptyList()
                },
                title = {
                    Text(
                        "Hiding files",
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                },
                text = {
                    Text(
                        "Hiding renames the file so other apps can't see it. You can unhide it anytime from here.",
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.sp,
                        color = colors.muted
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showFirstTimeHideWarning = false
                            onAction(AppAction.SetHasSeenHideWarning(true))
                            if (pendingHideFiles.isNotEmpty()) {
                                onAction(AppAction.ToggleHideFiles(pendingHideFiles))
                                if (state.isSelectionMode) {
                                    onAction(AppAction.ClearSelection)
                                }
                                pendingHideFiles = emptyList()
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                    ) {
                        Text("Got it", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showFirstTimeHideWarning = false
                            pendingHideFiles = emptyList()
                        }
                    ) {
                        Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
                    }
                },
                shape = RoundedCornerShape(28.dp),
                containerColor = colors.container
            )
        }

        if (state.pendingHideConflict != null) {
            val colors = ExpressiveTheme.colors
            val conflict = state.pendingHideConflict!!
            GradientAlertDialog(
                onDismissRequest = {
                    onAction(AppAction.DismissHideConflict)
                },
                title = {
                    Text(
                        "Item already exists",
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "An item named \"${conflict.targetName}\" already exists in this destination.",
                            fontFamily = LocalAppFont.current,
                            fontSize = 14.sp,
                            color = colors.text
                        )
                        Text(
                            "Would you like to overwrite it, rename to \"${conflict.suggestedName}\", or skip?",
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.sp,
                            color = colors.muted
                        )
                    }
                },
                confirmButton = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                onAction(AppAction.ResolveHideConflict(com.filo.filemanager.data.core.ConflictResolution.Rename(conflict.suggestedName)))
                            }
                        ) {
                            Text("Rename", fontFamily = LocalAppFont.current, color = colors.accent, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                onAction(AppAction.ResolveHideConflict(com.filo.filemanager.data.core.ConflictResolution.Overwrite))
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
                        ) {
                            Text("Overwrite", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            onAction(AppAction.DismissHideConflict)
                        }
                    ) {
                        Text("Skip", fontFamily = LocalAppFont.current, color = colors.muted)
                    }
                },
                shape = RoundedCornerShape(28.dp),
                containerColor = colors.container
            )
        }
    }
}

