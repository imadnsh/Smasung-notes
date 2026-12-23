package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ai.AiActionType
import com.example.ai.configureAppCheck
import com.example.data.ApkExtractor
import com.example.data.AppLanguage
import com.example.data.AppThemeMode
import com.example.data.LocaleHelper
import com.example.data.TextDirPreference
import com.example.data.db.AttachmentType
import com.example.data.db.NoteSerializers
import com.example.ui.AppEvent
import com.example.ui.MainViewModel
import com.example.ui.components.AiBottomSheet
import com.example.ui.components.LibraryFilter
import com.example.ui.components.LibraryGridScreen
import com.example.ui.components.NoteEditorScreen
import com.example.ui.components.OfficeWorkspaceScreen
import com.example.ui.components.PdfWorkspaceScreen
import com.example.ui.components.SamsungMenuBg
import com.example.ui.components.SidebarDrawerContent
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SamNotesTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

const val ROUTE_LIBRARY = "library"
const val ROUTE_EDITOR = "editor"
const val ROUTE_PDF_WORKSPACE = "pdf_workspace"
const val ROUTE_OFFICE_WORKSPACE = "office_workspace"
const val ROUTE_SETTINGS = "settings"

private val SUPPORTED_DOC_MIMES = arrayOf(
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain",
    "text/csv",
    "text/tab-separated-values",
    "text/rtf",
    "application/rtf",
    "application/octet-stream"
)

class MainActivity : ComponentActivity() {
    private val incomingDocumentIntent = MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        if (savedInstanceState == null && isExternalDocumentIntent(intent)) {
            incomingDocumentIntent.value = intent
        }

        enableEdgeToEdge()

        setContent {
            val viewModel: MainViewModel = viewModel()
            val prefs by viewModel.prefs.collectAsStateWithLifecycle()
            val baseContext = LocalContext.current
            val pendingIntent by incomingDocumentIntent.collectAsStateWithLifecycle()

            val effectiveLanguage = remember(prefs.appLanguage, prefs.defaultDirection, baseContext) {
                when (prefs.appLanguage) {
                    AppLanguage.ARABIC -> "ar"
                    AppLanguage.ENGLISH -> "en"
                    AppLanguage.SYSTEM -> LocaleHelper.resolveLanguageCode(prefs.appLanguage, baseContext)
                }
            }
            val localizedCtx = remember(prefs.appLanguage, baseContext) {
                LocaleHelper.localizedContext(baseContext, prefs.appLanguage)
            }
            val layoutDirection = if (effectiveLanguage == "ar" ||
                (prefs.appLanguage == AppLanguage.SYSTEM && prefs.defaultDirection == TextDirPreference.RTL)
            ) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            CompositionLocalProvider(
                LocalContext provides localizedCtx,
                LocalLayoutDirection provides layoutDirection,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity
            ) {
                SamNotesTheme(
                    darkTheme = prefs.themeMode == AppThemeMode.DARK,
                    isArabic = effectiveLanguage == "ar"
                ) {
                    SamNotesApp(
                        viewModel = viewModel,
                        pendingExternalIntent = pendingIntent,
                        onExternalIntentConsumed = { incomingDocumentIntent.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isExternalDocumentIntent(intent)) {
            incomingDocumentIntent.value = intent
        }
    }

    private fun isExternalDocumentIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data != null
            Intent.ACTION_SEND -> extractStreamUri(intent) != null
            else -> false
        }
    }
}

@Suppress("DEPRECATION")
private fun extractStreamUri(intent: Intent): Uri? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    } else {
        intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
    }
}

@Composable
private fun SamNotesApp(
    viewModel: MainViewModel,
    pendingExternalIntent: Intent? = null,
    onExternalIntentConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val allActiveNotes by viewModel.allActiveNotes.collectAsStateWithLifecycle()
    val recycleBinNotes by viewModel.recycleBinNotes.collectAsStateWithLifecycle()
    val filteredNotes by viewModel.filteredNotes.collectAsStateWithLifecycle()
    val currentFilter by viewModel.currentFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()

    val editorTitle by viewModel.editorTitle.collectAsStateWithLifecycle()
    val editorBlocks by viewModel.editorBlocks.collectAsStateWithLifecycle()
    val editorStrokes by viewModel.editorStrokes.collectAsStateWithLifecycle()
    val editorDirection by viewModel.editorDirection.collectAsStateWithLifecycle()
    val editorFontSize by viewModel.editorFontSize.collectAsStateWithLifecycle()
    val editorPinned by viewModel.editorPinned.collectAsStateWithLifecycle()
    val editorFolderId by viewModel.editorFolderId.collectAsStateWithLifecycle()
    val editorAttachments by viewModel.editorAttachments.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()
    val activeAttachment by viewModel.activeAttachment.collectAsStateWithLifecycle()
    val openInInkMode by viewModel.openInInkMode.collectAsStateWithLifecycle()

    val showAiSheet by viewModel.showAiSheet.collectAsStateWithLifecycle()
    val aiSheetState by viewModel.aiSheetState.collectAsStateWithLifecycle()

    val isExtractingApk by viewModel.isExtractingApk.collectAsStateWithLifecycle()
    val lastExtractedPath by viewModel.lastExtractedPath.collectAsStateWithLifecycle()
    val storedDebugToken by viewModel.storedDebugToken.collectAsStateWithLifecycle()
    val appCheckMode by viewModel.appCheckMode.collectAsStateWithLifecycle()
    val isTestingAi by viewModel.isTestingAi.collectAsStateWithLifecycle()
    val noteAttachments by viewModel.noteAttachments.collectAsStateWithLifecycle()
    val openedFilesCount by viewModel.openedFilesCount.collectAsStateWithLifecycle()
    val convertingFormat by viewModel.convertingFormat.collectAsStateWithLifecycle()

    val copiedMsg = stringResource(R.string.ai_copied_msg)

    var pendingJsonToWrite by remember { mutableStateOf<String?>(null) }
    var pendingAiAction by remember { mutableStateOf<AiActionType?>(null) }
    var pendingSummaryLen by remember { mutableStateOf(com.example.ai.SummaryLength.STANDARD) }
    var pendingStudioMode by remember { mutableStateOf(com.example.ai.CreativeStudioMode.FLASHCARDS) }

    val apkSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ApkExtractor.APK_MIME_TYPE)
    ) { uri ->
        if (uri != null) viewModel.extractApkToDocumentUri(uri)
    }

    val jsonExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val content = pendingJsonToWrite
        pendingJsonToWrite = null
        if (uri != null && content != null) {
            viewModel.writeTextToUri(uri, content)
        }
    }

    val jsonImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importBackupFromUri(uri)
    }

    val quickPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importExternalDocumentUri(
                uri = uri,
                showImportedToast = false,
                onOpenPdf = { navController.navigate(ROUTE_PDF_WORKSPACE) },
                onOpenOffice = { navController.navigate(ROUTE_OFFICE_WORKSPACE) },
                onOpenEditor = { navController.navigate(ROUTE_EDITOR) }
            )
        }
    }

    val attachPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachDocumentToCurrentNote(uri) { att ->
                when (att.type) {
                    AttachmentType.WORD.name,
                    AttachmentType.EXCEL.name,
                    AttachmentType.POWERPOINT.name -> {
                        viewModel.openAttachmentWorkspace(att)
                        navController.navigate(ROUTE_OFFICE_WORKSPACE)
                    }
                    AttachmentType.PDF.name -> {
                        viewModel.openAttachmentWorkspace(att)
                        navController.navigate(ROUTE_PDF_WORKSPACE)
                    }
                    else -> Unit
                }
            }
        }
    }

    val attachImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.attachFileToCurrentNote(uri, isPdf = false)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) {
            viewModel.attachCameraBitmap(bmp) {
                navController.navigate(ROUTE_PDF_WORKSPACE)
            }
        }
    }

    val folderCounts = remember(allActiveNotes) {
        allActiveNotes.groupingBy { it.folderId.orEmpty() }.eachCount()
    }

    // Handle external "Open with SamNotes AI" / Share-to intents from WhatsApp, Files, etc.
    LaunchedEffect(pendingExternalIntent) {
        val ext = pendingExternalIntent ?: return@LaunchedEffect
        val uri = when (ext.action) {
            Intent.ACTION_VIEW -> ext.data
            Intent.ACTION_SEND -> extractStreamUri(ext)
            else -> null
        }
        val explicitMime = ext.type
        onExternalIntentConsumed()
        if (uri != null) {
            viewModel.importExternalDocumentUri(
                uri = uri,
                explicitMimeType = explicitMime,
                showImportedToast = true,
                onOpenPdf = { navController.navigate(ROUTE_PDF_WORKSPACE) },
                onOpenOffice = { navController.navigate(ROUTE_OFFICE_WORKSPACE) },
                onOpenEditor = { navController.navigate(ROUTE_EDITOR) }
            )
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AppEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is AppEvent.LaunchApkCreateDocument -> {
                    apkSaveLauncher.launch(event.suggestedName)
                }
                is AppEvent.LaunchExportBackupJson -> {
                    pendingJsonToWrite = event.jsonContent
                    jsonExportLauncher.launch(event.suggestedName)
                }
                is AppEvent.LaunchShareText -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, event.title)
                        putExtra(Intent.EXTRA_TEXT, event.text)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, event.title))
                }
                is AppEvent.LaunchShareFile -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = event.mimeType
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        clipData = ClipData.newRawUri(event.title, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, event.title))
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = ROUTE_LIBRARY,
        modifier = Modifier.fillMaxSize()
    ) {
        composable(ROUTE_LIBRARY) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = Color.Black.copy(alpha = 0.56f),
                drawerContent = {
                    SidebarDrawerContent(
                        currentFilter = currentFilter,
                        allNotesCount = allActiveNotes.size,
                        openedFilesCount = openedFilesCount,
                        recycleBinCount = recycleBinNotes.size,
                        folders = folders,
                        folderCounts = folderCounts,
                        onSelectFilter = { filter ->
                            viewModel.selectFilter(filter)
                            scope.launch { drawerState.close() }
                        },
                        onCreateFolder = viewModel::createFolder,
                        onRenameFolder = viewModel::renameFolder,
                        onDeleteFolder = viewModel::deleteFolder,
                        onOpenSettings = {
                            scope.launch { drawerState.close() }
                            navController.navigate(ROUTE_SETTINGS)
                        }
                    )
                }
            ) {
                LibraryGridScreen(
                    currentFilter = currentFilter,
                    notes = filteredNotes,
                    folders = folders,
                    noteAttachments = noteAttachments,
                    searchQuery = searchQuery,
                    isGridView = prefs.isGridView,
                    sortOrder = prefs.sortOrder,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onSelectFolder = { folder ->
                        viewModel.selectFilter(LibraryFilter.Folder(folder.id, folder.name))
                    },
                    onQuickImportPdf = {
                        quickPdfLauncher.launch(SUPPORTED_DOC_MIMES)
                    },
                    onCreateQuickSketch = {
                        viewModel.createQuickSketchNote {
                            navController.navigate(ROUTE_EDITOR)
                        }
                    },
                    onToggleView = viewModel::toggleGridView,
                    onChangeSortOrder = viewModel::setSortOrder,
                    onOpenNote = { note ->
                        viewModel.openNoteSmart(
                            note = note,
                            onOpenEditor = { navController.navigate(ROUTE_EDITOR) },
                            onOpenPdf = { navController.navigate(ROUTE_PDF_WORKSPACE) },
                            onOpenOffice = { navController.navigate(ROUTE_OFFICE_WORKSPACE) }
                        )
                    },
                    onCreateNote = {
                        viewModel.createNewNote {
                            navController.navigate(ROUTE_EDITOR)
                        }
                    },
                    onTogglePin = viewModel::togglePin,
                    onSoftDeleteNote = viewModel::softDelete,
                    onRestoreNote = viewModel::restore,
                    onDeletePermanently = viewModel::deletePermanently,
                    onEmptyRecycleBin = viewModel::emptyRecycleBin
                )
            }
        }

        composable(ROUTE_EDITOR) {
            NoteEditorScreen(
                title = editorTitle,
                blocks = editorBlocks,
                strokes = editorStrokes,
                attachments = editorAttachments,
                folders = folders,
                currentFolderId = editorFolderId,
                direction = editorDirection,
                fontSizeSp = editorFontSize,
                isPinned = editorPinned,
                isDarkTheme = prefs.themeMode == AppThemeMode.DARK,
                canUndo = canUndo,
                canRedo = canRedo,
                onBack = {
                    viewModel.setOpenInInkMode(false)
                    viewModel.flushCurrentNote()
                    navController.popBackStack()
                },
                onTitleChanged = viewModel::updateEditorTitle,
                onBlocksChanged = viewModel::updateEditorBlocks,
                onStrokesChanged = viewModel::updateEditorStrokes,
                onDirectionChanged = viewModel::updateEditorDirection,
                onFontSizeChanged = viewModel::updateEditorFontSize,
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onPickImage = {
                    attachImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onPickPdf = {
                    attachPdfLauncher.launch(SUPPORTED_DOC_MIMES)
                },
                onCaptureCamera = {
                    cameraLauncher.launch(null)
                },
                onOpenAttachmentWorkspace = { att ->
                    viewModel.openAttachmentWorkspace(att)
                    when (att.type) {
                        AttachmentType.WORD.name,
                        AttachmentType.EXCEL.name,
                        AttachmentType.POWERPOINT.name -> navController.navigate(ROUTE_OFFICE_WORKSPACE)
                        else -> navController.navigate(ROUTE_PDF_WORKSPACE)
                    }
                },
                onRemoveAttachment = viewModel::removeAttachment,
                onExportText = viewModel::shareCurrentNoteAsText,
                onExportJson = viewModel::exportCurrentNoteJson,
                onConvertNote = { targetFormat ->
                    viewModel.convertDocument(
                        targetFormat = targetFormat,
                        title = editorTitle,
                        plainText = NoteSerializers.blocksToPlainText(editorBlocks)
                    )
                },
                onMoveToFolder = viewModel::moveEditorNoteToFolder,
                onTogglePin = viewModel::toggleEditorPin,
                onMoveToRecycleBin = {
                    viewModel.moveEditorNoteToRecycleBin {
                        navController.popBackStack()
                    }
                },
                onOpenAiSheet = {
                    pendingAiAction = null
                    viewModel.openAiMenu()
                },
                startInInkMode = openInInkMode,
                isSelectingForAi = pendingAiAction != null,
                onCancelAiSelection = { pendingAiAction = null },
                onConfirmAiSelection = { selectedText ->
                    val action = pendingAiAction ?: AiActionType.SUMMARISE
                    pendingAiAction = null
                    viewModel.runTextAiAction(
                        action = action,
                        summaryLength = pendingSummaryLen,
                        studioMode = pendingStudioMode,
                        overrideSourceText = selectedText
                    )
                }
            )
        }

        composable(ROUTE_PDF_WORKSPACE) {
            val att = activeAttachment
            if (att != null) {
                PdfWorkspaceScreen(
                    attachment = att,
                    isPinned = editorPinned,
                    defaultReadingMode = prefs.pdfReadingMode,
                    onBack = { navController.popBackStack() },
                    onRunVisionOcr = { croppedBitmap ->
                        viewModel.runVisionOcr(croppedBitmap)
                    },
                    onSummarizeExtractedText = { extractedText ->
                        viewModel.runTextAiAction(
                            action = AiActionType.SUMMARISE,
                            overrideSourceText = extractedText
                        )
                    },
                    onConvertDocument = { targetFormat, extractedText ->
                        viewModel.convertDocument(
                            targetFormat = targetFormat,
                            title = att.displayName.substringBeforeLast('.').ifBlank { editorTitle },
                            plainText = extractedText
                        )
                    },
                    onPickPdf = {
                        attachPdfLauncher.launch(SUPPORTED_DOC_MIMES)
                    },
                    onPickImage = {
                        attachImageLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onCaptureCamera = {
                        cameraLauncher.launch(null)
                    },
                    onOpenDrawing = {
                        viewModel.setOpenInInkMode(true)
                        if (!navController.popBackStack(ROUTE_EDITOR, false)) {
                            navController.navigate(ROUTE_EDITOR)
                        }
                    },
                    onTogglePin = viewModel::toggleEditorPin,
                    onShareNote = viewModel::shareCurrentNoteAsText,
                    onExportJson = viewModel::exportCurrentNoteJson,
                    onDeleteNote = {
                        viewModel.moveEditorNoteToRecycleBin {
                            navController.popBackStack(ROUTE_LIBRARY, false)
                        }
                    },
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }

        composable(ROUTE_OFFICE_WORKSPACE) {
            val att = activeAttachment
            if (att != null) {
                OfficeWorkspaceScreen(
                    attachment = att,
                    isPinned = editorPinned,
                    onBack = { navController.popBackStack() },
                    onSummarizeText = { text ->
                        viewModel.runTextAiAction(
                            action = AiActionType.SUMMARISE,
                            overrideSourceText = text
                        )
                    },
                    onConvertDocument = { targetFormat, parsedDoc ->
                        viewModel.convertDocument(
                            targetFormat = targetFormat,
                            title = att.displayName.substringBeforeLast('.').ifBlank { editorTitle },
                            plainText = parsedDoc?.plainText.orEmpty(),
                            parsedDocument = parsedDoc
                        )
                    },
                    onTogglePin = viewModel::toggleEditorPin,
                    onShareText = { text ->
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, att.displayName)
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, att.displayName))
                    },
                    onExportJson = viewModel::exportCurrentNoteJson,
                    onDeleteNote = {
                        viewModel.moveEditorNoteToRecycleBin {
                            navController.popBackStack(ROUTE_LIBRARY, false)
                        }
                    },
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }

        composable(ROUTE_SETTINGS) {
            SettingsScreen(
                prefs = prefs,
                isExtractingApk = isExtractingApk,
                lastExtractedPath = lastExtractedPath,
                storedDebugToken = storedDebugToken,
                appCheckMode = appCheckMode,
                onBack = { navController.popBackStack() },
                onThemeModeChanged = viewModel::setThemeMode,
                onDefaultDirectionChanged = viewModel::setDefaultDirection,
                onLanguageChanged = viewModel::setAppLanguage,
                onAiFastModeChanged = viewModel::setAiFastMode,
                onPdfReadingModeChanged = viewModel::setPdfReadingMode,
                onExportBackupClick = viewModel::requestExportBackup,
                onImportBackupClick = {
                    jsonImportLauncher.launch(arrayOf("application/json", "text/plain"))
                },
                onExtractApkClick = viewModel::extractApkToDownloads,
                onApplyDebugToken = viewModel::applyVirtualDeviceToken,
                onResetDebugToken = viewModel::resetVirtualDeviceToken,
                onShowToastMessage = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
                isTestingAi = isTestingAi,
                onTestAiClick = viewModel::testAiConnection
            )
        }
    }

    if (showAiSheet) {
        AiBottomSheet(
            state = aiSheetState,
            onDismiss = viewModel::dismissAiSheet,
            onRunTextAction = { action, length, studio ->
                val nonBlankBlocks = editorBlocks.count { it.text.isNotBlank() }
                if (action == AiActionType.SUMMARISE && nonBlankBlocks > 1) {
                    // Samsung Notes flow: select exact paragraphs first, then tap "Generate summary"
                    pendingAiAction = action
                    pendingSummaryLen = length
                    pendingStudioMode = studio
                    viewModel.dismissAiSheet()
                } else {
                    viewModel.runTextAiAction(action, length, studio)
                }
            },
            onCancel = viewModel::cancelAiJob,
            onCopy = { text ->
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("SamNotes AI", text))
                scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
            },
            onReplace = { text ->
                viewModel.replaceNoteWithAiResult(text)
                viewModel.dismissAiSheet()
            },
            onAddToNote = { text ->
                viewModel.addAiResultToNote(text)
                viewModel.dismissAiSheet()
            },
            onTranslateResult = { text ->
                viewModel.runTextAiAction(
                    action = AiActionType.TRANSLATE,
                    overrideSourceText = text
                )
            },
            onResummarise = { sourceText, length ->
                viewModel.runTextAiAction(
                    action = AiActionType.SUMMARISE,
                    summaryLength = length,
                    overrideSourceText = sourceText
                )
            },
            onReOcrRegion = { result ->
                val bmp = result.lastCropBitmap
                if (bmp != null) {
                    // Upgrade Re-OCR automatically to high-accuracy Gemini 4 Hydrogen
                    viewModel.runVisionOcr(bmp, result.lastHintText, forceHighAccuracy = true)
                }
            },
            onRetryLastCrop = { bmp, hint ->
                viewModel.runVisionOcr(bmp, hint)
            }
        )
    }

    // Host Snackbar and floating conversion progress indicator cleanly
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = convertingFormat != null,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            val fmtLabel = convertingFormat?.extension?.uppercase().orEmpty()
            Surface(
                color = SamsungMenuBg,
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.converting_progress, fmtLabel),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
                .navigationBarsPadding()
        )
    }
}
