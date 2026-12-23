package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ai.AiActionType
import com.example.ai.AiSheetResult
import com.example.ai.AiSheetState
import com.example.ai.AppCheckActiveMode
import com.example.ai.CreativeStudioMode
import com.example.ai.NotesAiRepository
import com.example.ai.SummaryLength
import com.example.ai.applyManualDebugToken
import com.example.ai.clearManualDebugToken
import com.example.ai.getActiveAppCheckMode
import com.example.ai.getStoredDebugToken
import com.example.ai.verifyAppCheckToken
import com.example.data.ApkExtractResult
import com.example.data.ApkExtractor
import com.example.data.AppLanguage
import com.example.data.AppThemeMode
import com.example.data.NoteSortOrder
import com.example.data.PdfReadingMode
import com.example.data.SamNotesPrefs
import com.example.data.SettingsRepository
import com.example.data.TextDirPreference
import com.example.data.db.AttachmentEntity
import com.example.data.db.AttachmentType
import com.example.data.db.BlockType
import com.example.data.db.FolderEntity
import com.example.data.db.InkStroke
import com.example.data.db.NoteEntity
import com.example.data.db.NoteSerializers
import com.example.data.db.NotesRepository
import com.example.data.db.RichBlock
import com.example.data.docs.DocumentConverter
import com.example.data.docs.DocumentFormatResolver
import com.example.data.docs.OfficeDocumentParser
import com.example.data.docs.ParsedDocument
import com.example.data.docs.TargetConvertFormat
import com.example.ui.components.LibraryFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface AppEvent {
    data class ShowMessage(val message: String) : AppEvent
    data class LaunchApkCreateDocument(val suggestedName: String) : AppEvent
    data class LaunchExportBackupJson(val suggestedName: String, val jsonContent: String) : AppEvent
    data class LaunchShareText(val title: String, val text: String) : AppEvent
    data class LaunchShareFile(val uri: Uri, val mimeType: String, val title: String) : AppEvent
}

data class EditorSnapshot(
    val title: String,
    val blocks: List<RichBlock>,
    val strokes: List<InkStroke>
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settingsRepo = SettingsRepository(appContext)
    private val notesRepo = NotesRepository(appContext)
    private val aiRepo = NotesAiRepository()

    val prefs: StateFlow<SamNotesPrefs> = settingsRepo.prefsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SamNotesPrefs()
    )

    val folders: StateFlow<List<FolderEntity>> = notesRepo.foldersFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val allActiveNotes: StateFlow<List<NoteEntity>> = notesRepo.activeNotesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val recycleBinNotes: StateFlow<List<NoteEntity>> = notesRepo.deletedNotesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val noteAttachments: StateFlow<Map<String, AttachmentEntity>> = notesRepo.allAttachmentsFlow
        .map { list ->
            list.groupBy { it.noteId }.mapValues { (_, items) ->
                items.sortedWith(
                    compareByDescending<AttachmentEntity> { attachmentPriority(it.type) }
                        .thenByDescending { it.createdAt }
                ).first()
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyMap()
        )

    private fun attachmentPriority(type: String): Int = when (type) {
        AttachmentType.PDF.name -> 4
        AttachmentType.POWERPOINT.name -> 3
        AttachmentType.WORD.name -> 3
        AttachmentType.EXCEL.name -> 3
        AttachmentType.IMAGE.name -> 2
        AttachmentType.TEXT.name -> 1
        else -> 0
    }

    val openedFilesCount: StateFlow<Int> = combine(allActiveNotes, noteAttachments) { active, attachments ->
        active.count { it.id in attachments || it.hasPdf }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0
    )

    private val _currentFilter = MutableStateFlow<LibraryFilter>(LibraryFilter.AllNotes)
    val currentFilter: StateFlow<LibraryFilter> = _currentFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val filterAndPrefs = combine(currentFilter, searchQuery, prefs) { filter, query, p ->
        Triple(filter, query, p)
    }

    val filteredNotes: StateFlow<List<NoteEntity>> = combine(
        allActiveNotes,
        recycleBinNotes,
        noteAttachments,
        filterAndPrefs
    ) { active, deleted, attachments, (filter, query, p) ->
        val base = when (filter) {
            LibraryFilter.AllNotes -> active
            LibraryFilter.OpenedFiles -> active.filter { it.id in attachments || it.hasPdf }
            LibraryFilter.RecycleBin -> deleted
            is LibraryFilter.Folder -> active.filter { it.folderId == filter.folderId }
        }
        val q = query.trim().lowercase()
        val matched = if (q.isEmpty()) base else base.filter { note ->
            note.title.lowercase().contains(q) ||
                note.plainTextIndex.lowercase().contains(q) ||
                note.ocrTextIndex.lowercase().contains(q)
        }
        if (filter is LibraryFilter.OpenedFiles) {
            // Keep strictly ordered by the most recently opened or imported file
            matched.sortedByDescending { it.updatedAt }
        } else {
            when (p.sortOrder) {
                NoteSortOrder.NEWEST -> matched.sortedWith(
                    compareByDescending<NoteEntity> { it.isPinned }.thenByDescending { it.updatedAt }
                )
                NoteSortOrder.OLDEST -> matched.sortedWith(
                    compareByDescending<NoteEntity> { it.isPinned }.thenBy { it.updatedAt }
                )
                NoteSortOrder.TITLE -> matched.sortedWith(
                    compareByDescending<NoteEntity> { it.isPinned }.thenBy { it.title.lowercase() }
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    // Active Editor State
    private val _editingNoteId = MutableStateFlow<String?>(null)
    val editingNoteId: StateFlow<String?> = _editingNoteId.asStateFlow()

    private val _editorTitle = MutableStateFlow("")
    val editorTitle: StateFlow<String> = _editorTitle.asStateFlow()

    private val _editorBlocks = MutableStateFlow<List<RichBlock>>(listOf(RichBlock()))
    val editorBlocks: StateFlow<List<RichBlock>> = _editorBlocks.asStateFlow()

    private val _editorStrokes = MutableStateFlow<List<InkStroke>>(emptyList())
    val editorStrokes: StateFlow<List<InkStroke>> = _editorStrokes.asStateFlow()

    private val _editorDirection = MutableStateFlow("RTL")
    val editorDirection: StateFlow<String> = _editorDirection.asStateFlow()

    private val _editorFontSize = MutableStateFlow(16f)
    val editorFontSize: StateFlow<Float> = _editorFontSize.asStateFlow()

    private val _editorPinned = MutableStateFlow(false)
    val editorPinned: StateFlow<Boolean> = _editorPinned.asStateFlow()

    private val _editorFolderId = MutableStateFlow<String?>(null)
    val editorFolderId: StateFlow<String?> = _editorFolderId.asStateFlow()

    private val _editorAttachments = MutableStateFlow<List<AttachmentEntity>>(emptyList())
    val editorAttachments: StateFlow<List<AttachmentEntity>> = _editorAttachments.asStateFlow()

    private var attachmentsJob: Job? = null
    private var saveJob: Job? = null
    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    // Active PDF/Image OCR workspace attachment
    private val _activeAttachment = MutableStateFlow<AttachmentEntity?>(null)
    val activeAttachment: StateFlow<AttachmentEntity?> = _activeAttachment.asStateFlow()

    private val _openInInkMode = MutableStateFlow(false)
    val openInInkMode: StateFlow<Boolean> = _openInInkMode.asStateFlow()

    // AI Bottom Sheet State
    private val _showAiSheet = MutableStateFlow(false)
    val showAiSheet: StateFlow<Boolean> = _showAiSheet.asStateFlow()

    private val _aiSheetState = MutableStateFlow<AiSheetState>(AiSheetState.Menu)
    val aiSheetState: StateFlow<AiSheetState> = _aiSheetState.asStateFlow()

    private var aiJob: Job? = null
    private var timerJob: Job? = null

    // Settings, APK Extractor & App Check Bridge
    private val _isExtractingApk = MutableStateFlow(false)
    val isExtractingApk: StateFlow<Boolean> = _isExtractingApk.asStateFlow()

    private val _lastExtractedPath = MutableStateFlow<String?>(null)
    val lastExtractedPath: StateFlow<String?> = _lastExtractedPath.asStateFlow()

    private val _storedDebugToken = MutableStateFlow(getStoredDebugToken(appContext))
    val storedDebugToken: StateFlow<String?> = _storedDebugToken.asStateFlow()

    private val _appCheckMode = MutableStateFlow(getActiveAppCheckMode(appContext))
    val appCheckMode: StateFlow<AppCheckActiveMode> = _appCheckMode.asStateFlow()

    private val _isTestingAi = MutableStateFlow(false)
    val isTestingAi: StateFlow<Boolean> = _isTestingAi.asStateFlow()

    private val _events = MutableSharedFlow<AppEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            notesRepo.ensureDefaultFolderAndCleanDemos()
        }
        viewModelScope.launch(Dispatchers.IO) {
            aiRepo.warmUp()
        }
    }

    // --- Library & Folders ---
    fun selectFilter(filter: LibraryFilter) {
        _currentFilter.value = filter
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun createFolder(name: String) {
        viewModelScope.launch { notesRepo.createFolder(name) }
    }

    fun renameFolder(folder: FolderEntity, newName: String) {
        viewModelScope.launch {
            notesRepo.renameFolder(folder, newName)
            val current = _currentFilter.value
            if (current is LibraryFilter.Folder && current.folderId == folder.id) {
                _currentFilter.value = LibraryFilter.Folder(folder.id, newName.trim())
            }
        }
    }

    fun deleteFolder(folder: FolderEntity) {
        viewModelScope.launch {
            notesRepo.deleteFolder(folder.id)
            val current = _currentFilter.value
            if (current is LibraryFilter.Folder && current.folderId == folder.id) {
                _currentFilter.value = LibraryFilter.AllNotes
            }
        }
    }

    // --- Note Lifecycle ---
    fun createNewNote(onOpened: () -> Unit) {
        viewModelScope.launch {
            _openInInkMode.value = false
            val targetFolder = (_currentFilter.value as? LibraryFilter.Folder)?.folderId
            val dir = prefs.value.defaultDirection.name
            val created = notesRepo.createNote(folderId = targetFolder, direction = dir)
            loadNoteIntoEditor(created)
            onOpened()
        }
    }

    fun createQuickSketchNote(onOpened: () -> Unit) {
        viewModelScope.launch {
            val targetFolder = (_currentFilter.value as? LibraryFilter.Folder)?.folderId
            val dir = prefs.value.defaultDirection.name
            val created = notesRepo.createNote(
                folderId = targetFolder,
                direction = dir,
                title = appContext.getString(R.string.action_quick_sketch)
            )
            loadNoteIntoEditor(created)
            _openInInkMode.value = true
            onOpened()
        }
    }

    fun quickImportPdf(uri: Uri, onOpenWorkspace: (AttachmentEntity) -> Unit) {
        viewModelScope.launch {
            try {
                _openInInkMode.value = false
                val targetFolder = (_currentFilter.value as? LibraryFilter.Folder)?.folderId
                val displayName = resolveDisplayName(uri) ?: "Document.pdf"
                val note = notesRepo.createNote(
                    folderId = targetFolder,
                    direction = prefs.value.defaultDirection.name,
                    title = displayName.substringBeforeLast('.')
                )
                val attachment = notesRepo.copyAttachmentIntoPrivateStorage(
                    noteId = note.id,
                    uri = uri,
                    isPdf = true,
                    displayName = displayName
                )
                loadNoteIntoEditor(note.copy(hasPdf = true))
                _activeAttachment.value = attachment
                onOpenWorkspace(attachment)
            } catch (e: Exception) {
                _events.tryEmit(AppEvent.ShowMessage(e.localizedMessage ?: "Failed to import PDF."))
            }
        }
    }

    fun openNote(note: NoteEntity, onOpened: () -> Unit) {
        if (note.deletedAt != null) return
        _openInInkMode.value = false
        viewModelScope.launch { notesRepo.touchNoteOpened(note.id) }
        loadNoteIntoEditor(note)
        onOpened()
    }

    fun openNoteSmart(
        note: NoteEntity,
        onOpenEditor: () -> Unit,
        onOpenPdf: () -> Unit,
        onOpenOffice: () -> Unit
    ) {
        if (note.deletedAt != null) return
        _openInInkMode.value = false
        loadNoteIntoEditor(note)
        viewModelScope.launch {
            notesRepo.touchNoteOpened(note.id)
            val cachedAtt = noteAttachments.value[note.id]
            val primaryAtt = cachedAtt ?: notesRepo.getAttachmentsForNote(note.id)
                .sortedWith(
                    compareByDescending<AttachmentEntity> { attachmentPriority(it.type) }
                        .thenByDescending { it.createdAt }
                )
                .firstOrNull()

            val isOpenedFilesFilter = _currentFilter.value is LibraryFilter.OpenedFiles
            val isDocumentNote = primaryAtt != null && (
                primaryAtt.type == AttachmentType.PDF.name ||
                    primaryAtt.type == AttachmentType.POWERPOINT.name ||
                    primaryAtt.type == AttachmentType.WORD.name ||
                    primaryAtt.type == AttachmentType.EXCEL.name
                ) && (
                isOpenedFilesFilter ||
                    note.plainTextIndex.isBlank() ||
                    note.plainTextIndex.trim() == note.title.trim() ||
                    note.title.trim() == primaryAtt.displayName.substringBeforeLast('.').trim()
                )

            if (isDocumentNote) {
                _activeAttachment.value = primaryAtt
                when (primaryAtt.type) {
                    AttachmentType.PDF.name -> onOpenPdf()
                    AttachmentType.POWERPOINT.name,
                    AttachmentType.WORD.name,
                    AttachmentType.EXCEL.name -> onOpenOffice()
                    else -> onOpenEditor()
                }
            } else if (isOpenedFilesFilter && primaryAtt?.type == AttachmentType.IMAGE.name) {
                _activeAttachment.value = primaryAtt
                onOpenPdf()
            } else {
                onOpenEditor()
            }
        }
    }

    fun setOpenInInkMode(enabled: Boolean) {
        _openInInkMode.value = enabled
    }

    private fun loadNoteIntoEditor(note: NoteEntity) {
        undoStack.clear()
        redoStack.clear()
        _canUndo.value = false
        _canRedo.value = false

        _editingNoteId.value = note.id
        _editorTitle.value = note.title
        _editorBlocks.value = NoteSerializers.decodeBlocks(note.blocksJson)
        _editorStrokes.value = NoteSerializers.decodeStrokes(note.inkStrokesJson)
        _editorDirection.value = note.direction
        _editorFontSize.value = note.fontSizeSp
        _editorPinned.value = note.isPinned
        _editorFolderId.value = note.folderId

        attachmentsJob?.cancel()
        attachmentsJob = viewModelScope.launch {
            notesRepo.observeAttachments(note.id).collect { list ->
                _editorAttachments.value = list
            }
        }
    }

    private fun pushUndoSnapshot() {
        undoStack.addLast(
            EditorSnapshot(
                title = _editorTitle.value,
                blocks = _editorBlocks.value,
                strokes = _editorStrokes.value
            )
        )
        if (undoStack.size > 30) undoStack.removeFirst()
        redoStack.clear()
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = false
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(
            EditorSnapshot(_editorTitle.value, _editorBlocks.value, _editorStrokes.value)
        )
        _editorTitle.value = prev.title
        _editorBlocks.value = prev.blocks
        _editorStrokes.value = prev.strokes
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
        scheduleSave()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(
            EditorSnapshot(_editorTitle.value, _editorBlocks.value, _editorStrokes.value)
        )
        _editorTitle.value = next.title
        _editorBlocks.value = next.blocks
        _editorStrokes.value = next.strokes
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
        scheduleSave()
    }

    fun updateEditorTitle(value: String) {
        pushUndoSnapshot()
        _editorTitle.value = value
        scheduleSave()
    }

    fun updateEditorBlocks(blocks: List<RichBlock>) {
        pushUndoSnapshot()
        _editorBlocks.value = blocks
        scheduleSave()
    }

    fun updateEditorStrokes(strokes: List<InkStroke>) {
        pushUndoSnapshot()
        _editorStrokes.value = strokes
        scheduleSave()
    }

    fun updateEditorDirection(dir: String) {
        _editorDirection.value = dir
        scheduleSave()
    }

    fun updateEditorFontSize(sizeSp: Float) {
        _editorFontSize.value = sizeSp
        scheduleSave()
    }

    private fun scheduleSave() {
        val id = _editingNoteId.value ?: return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(280)
            persistCurrentNote(id)
        }
    }

    fun flushCurrentNote() {
        val id = _editingNoteId.value ?: return
        saveJob?.cancel()
        viewModelScope.launch { persistCurrentNote(id) }
    }

    private suspend fun persistCurrentNote(id: String) {
        val existing = notesRepo.getNoteById(id) ?: return
        notesRepo.saveNote(
            existing.copy(
                title = _editorTitle.value,
                blocksJson = NoteSerializers.encodeBlocks(_editorBlocks.value),
                inkStrokesJson = NoteSerializers.encodeStrokes(_editorStrokes.value),
                direction = _editorDirection.value,
                fontSizeSp = _editorFontSize.value,
                isPinned = _editorPinned.value,
                folderId = _editorFolderId.value
            )
        )
    }

    fun toggleEditorPin() {
        val id = _editingNoteId.value ?: return
        val next = !_editorPinned.value
        _editorPinned.value = next
        viewModelScope.launch { notesRepo.setNotePinned(id, next) }
    }

    fun moveEditorNoteToFolder(folderId: String?) {
        val id = _editingNoteId.value ?: return
        _editorFolderId.value = folderId
        viewModelScope.launch { notesRepo.moveNoteToFolder(id, folderId) }
    }

    fun moveEditorNoteToRecycleBin(onDone: () -> Unit) {
        val id = _editingNoteId.value ?: return
        viewModelScope.launch {
            notesRepo.softDeleteNote(id)
            _events.tryEmit(AppEvent.ShowMessage(appContext.getString(R.string.editor_moved_to_bin)))
            onDone()
        }
    }

    fun togglePin(note: NoteEntity) {
        viewModelScope.launch { notesRepo.setNotePinned(note.id, !note.isPinned) }
    }

    fun softDelete(note: NoteEntity) {
        viewModelScope.launch { notesRepo.softDeleteNote(note.id) }
    }

    fun restore(note: NoteEntity) {
        viewModelScope.launch { notesRepo.restoreNote(note.id) }
    }

    fun deletePermanently(note: NoteEntity) {
        viewModelScope.launch { notesRepo.deleteNotePermanently(note.id) }
    }

    fun emptyRecycleBin() {
        viewModelScope.launch { notesRepo.emptyRecycleBin() }
    }

    fun attachFileToCurrentNote(uri: Uri, isPdf: Boolean) {
        val id = _editingNoteId.value ?: return
        viewModelScope.launch {
            try {
                val name = resolveDisplayName(uri) ?: if (isPdf) "Document.pdf" else "Image.png"
                val att = notesRepo.copyAttachmentIntoPrivateStorage(id, uri, isPdf, name)
                _activeAttachment.value = att
            } catch (e: Exception) {
                _events.tryEmit(AppEvent.ShowMessage(e.localizedMessage ?: "Failed to attach file."))
            }
        }
    }

    fun attachCameraBitmap(bitmap: Bitmap, onReady: () -> Unit = {}) {
        val id = _editingNoteId.value ?: return
        viewModelScope.launch {
            try {
                val att = notesRepo.saveBitmapAttachment(
                    noteId = id,
                    bitmap = bitmap,
                    displayName = "Scan_${System.currentTimeMillis() % 10_000}.png"
                )
                _activeAttachment.value = att
                onReady()
            } catch (e: Exception) {
                _events.tryEmit(
                    AppEvent.ShowMessage(e.localizedMessage ?: "Failed to save camera photo.")
                )
            }
        }
    }

    fun removeAttachment(att: AttachmentEntity) {
        viewModelScope.launch { notesRepo.removeAttachment(att) }
    }

    fun openAttachmentWorkspace(att: AttachmentEntity) {
        _activeAttachment.value = att
        viewModelScope.launch { notesRepo.touchNoteOpened(att.noteId) }
    }

    fun shareCurrentNoteAsText() {
        val body = NoteSerializers.blocksToPlainText(_editorBlocks.value)
        _events.tryEmit(AppEvent.LaunchShareText(_editorTitle.value, body))
    }

    fun exportCurrentNoteJson() {
        val id = _editingNoteId.value ?: return
        viewModelScope.launch {
            persistCurrentNote(id)
            val note = notesRepo.getNoteById(id) ?: return@launch
            val json = notesRepo.exportSingleNoteJson(note)
            val safeName = note.title.ifBlank { "note" }.replace(Regex("[^A-Za-z0-9_-]"), "_")
            _events.tryEmit(AppEvent.LaunchExportBackupJson("${safeName}.json", json))
        }
    }

    // --- AI Bottom Sheet & Vision OCR ---
    fun openAiMenu() {
        _aiSheetState.value = AiSheetState.Menu
        _showAiSheet.value = true
    }

    fun dismissAiSheet() {
        cancelAiJob()
        _showAiSheet.value = false
    }

    fun cancelAiJob() {
        aiJob?.cancel()
        aiJob = null
        timerJob?.cancel()
        timerJob = null
        if (_aiSheetState.value is AiSheetState.Loading || _aiSheetState.value is AiSheetState.Streaming) {
            _aiSheetState.value = AiSheetState.Menu
        }
    }

    private fun startLoadingTimer(action: AiActionType) {
        timerJob?.cancel()
        _aiSheetState.value = AiSheetState.Loading(elapsedSeconds = 0, action = action)
        timerJob = viewModelScope.launch {
            var sec = 0
            while (isActive) {
                delay(1_000)
                sec++
                val current = _aiSheetState.value
                if (current is AiSheetState.Loading) {
                    _aiSheetState.value = AiSheetState.Loading(elapsedSeconds = sec, action = action)
                } else if (current is AiSheetState.Streaming) {
                    _aiSheetState.value = current.copy(elapsedSeconds = sec)
                }
            }
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return runCatching {
            val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    private fun formatAiError(e: Throwable): String {
        Log.e("MainViewModel", "AI request failed", e)
        if (!isNetworkAvailable()) {
            return appContext.getString(R.string.ai_offline_error)
        }
        val msg = e.message.orEmpty()
        val lower = msg.lowercase()
        if (e is TimeoutCancellationException ||
            "timeout" in lower || "timed out" in lower || "deadline" in lower
        ) {
            return appContext.getString(R.string.ai_timeout_error)
        }
        if ("app check" in lower || "recaptcha" in lower || "attestation" in lower ||
            "403" in lower || "unauthenticated" in lower || "permission_denied" in lower ||
            "placeholder" in lower || "token" in lower && "invalid" in lower
        ) {
            val snippet = msg.replace('\n', ' ').trim().take(72).ifBlank { e.javaClass.simpleName }
            return appContext.getString(R.string.ai_appcheck_device_error, snippet)
        }
        return e.localizedMessage?.takeIf { it.isNotBlank() } ?: "AI request failed."
    }

    fun testAiConnection() {
        if (_isTestingAi.value) return
        if (!isNetworkAvailable()) {
            _events.tryEmit(AppEvent.ShowMessage(appContext.getString(R.string.ai_offline_error)))
            return
        }
        viewModelScope.launch {
            _isTestingAi.value = true
            try {
                val probe = verifyAppCheckToken(appContext)
                if (probe.isFailure) {
                    val err = probe.exceptionOrNull() ?: IllegalStateException("App Check failed")
                    _events.tryEmit(AppEvent.ShowMessage(formatAiError(err)))
                    return@launch
                }
                val modelName = aiRepo.pingConnection(preferFast = prefs.value.aiFastMode)
                _events.tryEmit(
                    AppEvent.ShowMessage(appContext.getString(R.string.ai_test_ok, modelName))
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(AppEvent.ShowMessage(formatAiError(e)))
            } finally {
                _isTestingAi.value = false
            }
        }
    }

    fun runVisionOcr(
        croppedBitmap: Bitmap,
        hintText: String? = null,
        forceHighAccuracy: Boolean = false
    ) {
        if (!isNetworkAvailable()) {
            _showAiSheet.value = true
            _aiSheetState.value = AiSheetState.Error(
                message = appContext.getString(R.string.ai_offline_error),
                lastCropBitmap = croppedBitmap,
                lastHintText = hintText
            )
            return
        }
        cancelAiJob()
        _showAiSheet.value = true
        startLoadingTimer(AiActionType.VISION_OCR)
        aiJob = viewModelScope.launch {
            try {
                val result = aiRepo.runVisionOcr(
                    croppedBitmap = croppedBitmap,
                    optionalRawHint = hintText,
                    preferFast = if (forceHighAccuracy) false else prefs.value.aiFastMode
                )
                timerJob?.cancel()
                _aiSheetState.value = AiSheetState.Success(result)
                // Index extracted OCR text for search inside Library
                _editingNoteId.value?.let { noteId ->
                    notesRepo.appendOcrText(noteId, result.originalText)
                }
            } catch (e: TimeoutCancellationException) {
                timerJob?.cancel()
                _aiSheetState.value = AiSheetState.Error(
                    message = formatAiError(e),
                    lastCropBitmap = croppedBitmap,
                    lastHintText = hintText
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                timerJob?.cancel()
                _aiSheetState.value = AiSheetState.Error(
                    message = formatAiError(e),
                    lastCropBitmap = croppedBitmap,
                    lastHintText = hintText
                )
            }
        }
    }

    fun runTextAiAction(
        action: AiActionType,
        summaryLength: SummaryLength = SummaryLength.STANDARD,
        studioMode: CreativeStudioMode = CreativeStudioMode.FLASHCARDS,
        overrideSourceText: String? = null
    ) {
        val text = overrideSourceText ?: NoteSerializers.blocksToPlainText(_editorBlocks.value)
        if (text.isBlank()) {
            _showAiSheet.value = true
            _aiSheetState.value = AiSheetState.Error(appContext.getString(R.string.ai_empty_note_error))
            return
        }
        if (!isNetworkAvailable()) {
            _showAiSheet.value = true
            _aiSheetState.value = AiSheetState.Error(appContext.getString(R.string.ai_offline_error))
            return
        }
        cancelAiJob()
        _showAiSheet.value = true
        startLoadingTimer(action)
        aiJob = viewModelScope.launch {
            try {
                val result = aiRepo.runTextAssistant(
                    action = action,
                    sourceText = text,
                    summaryLength = summaryLength,
                    studioMode = studioMode,
                    preferFast = prefs.value.aiFastMode,
                    onPartial = { partial ->
                        val sec = when (val cur = _aiSheetState.value) {
                            is AiSheetState.Loading -> cur.elapsedSeconds
                            is AiSheetState.Streaming -> cur.elapsedSeconds
                            else -> 0
                        }
                        _aiSheetState.value = AiSheetState.Streaming(
                            partialText = partial,
                            elapsedSeconds = sec,
                            action = action
                        )
                    }
                )
                timerJob?.cancel()
                _aiSheetState.value = AiSheetState.Success(result)
            } catch (e: TimeoutCancellationException) {
                timerJob?.cancel()
                _aiSheetState.value = AiSheetState.Error(formatAiError(e))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                timerJob?.cancel()
                _aiSheetState.value = AiSheetState.Error(formatAiError(e))
            }
        }
    }

    fun addAiResultToNote(text: String) {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val newBlocks = lines.map { line ->
            when {
                line.startsWith("# ") -> RichBlock(type = BlockType.HEADING, text = line.removePrefix("# "))
                line.startsWith("• ") -> RichBlock(type = BlockType.BULLET, text = line.removePrefix("• "))
                line.startsWith("- ") -> RichBlock(type = BlockType.BULLET, text = line.removePrefix("- "))
                line.startsWith("[ ] ") -> RichBlock(type = BlockType.CHECKLIST, text = line.removePrefix("[ ] "))
                line.startsWith("[x] ") -> RichBlock(type = BlockType.CHECKLIST, text = line.removePrefix("[x] "), checked = true)
                else -> RichBlock(type = BlockType.PARAGRAPH, text = line)
            }
        }
        updateEditorBlocks(_editorBlocks.value + newBlocks)
        _events.tryEmit(AppEvent.ShowMessage(appContext.getString(R.string.ai_added_msg)))
    }

    fun replaceNoteWithAiResult(text: String) {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val newBlocks = lines.map { line ->
            when {
                line.startsWith("# ") -> RichBlock(type = BlockType.HEADING, text = line.removePrefix("# "))
                line.startsWith("• ") -> RichBlock(type = BlockType.BULLET, text = line.removePrefix("• "))
                line.startsWith("- ") -> RichBlock(type = BlockType.BULLET, text = line.removePrefix("- "))
                line.startsWith("[ ] ") -> RichBlock(type = BlockType.CHECKLIST, text = line.removePrefix("[ ] "))
                line.startsWith("[x] ") -> RichBlock(type = BlockType.CHECKLIST, text = line.removePrefix("[x] "), checked = true)
                else -> RichBlock(type = BlockType.PARAGRAPH, text = line)
            }
        }.ifEmpty { listOf(RichBlock(text = text)) }
        updateEditorBlocks(newBlocks)
        _events.tryEmit(AppEvent.ShowMessage(appContext.getString(R.string.ai_replaced_msg)))
    }

    // --- Settings, Backup & Preserved Extract APK ---
    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    fun setDefaultDirection(dir: TextDirPreference) {
        viewModelScope.launch { settingsRepo.setDefaultDirection(dir) }
    }

    fun setAppLanguage(lang: AppLanguage) {
        viewModelScope.launch { settingsRepo.setAppLanguage(lang) }
    }

    fun toggleGridView() {
        viewModelScope.launch { settingsRepo.setGridView(!prefs.value.isGridView) }
    }

    fun setSortOrder(order: NoteSortOrder) {
        viewModelScope.launch { settingsRepo.setSortOrder(order) }
    }

    fun setAiFastMode(fast: Boolean) {
        viewModelScope.launch { settingsRepo.setAiFastMode(fast) }
    }

    fun setPdfReadingMode(mode: PdfReadingMode) {
        viewModelScope.launch { settingsRepo.setPdfReadingMode(mode) }
    }

    private val _convertingFormat = MutableStateFlow<TargetConvertFormat?>(null)
    val convertingFormat: StateFlow<TargetConvertFormat?> = _convertingFormat.asStateFlow()

    fun convertDocument(
        targetFormat: TargetConvertFormat,
        title: String,
        plainText: String,
        parsedDocument: ParsedDocument? = null
    ) {
        if (_convertingFormat.value != null) return
        viewModelScope.launch {
            _convertingFormat.value = targetFormat
            try {
                val safeTitle = title.ifBlank { _editorTitle.value }.ifBlank { "SamNotes_Document" }
                val safeText = plainText.ifBlank { NoteSerializers.blocksToPlainText(_editorBlocks.value) }
                val output = DocumentConverter.convertAndSaveToDownloads(
                    context = appContext,
                    title = safeTitle,
                    targetFormat = targetFormat,
                    plainText = safeText,
                    parsedDocument = parsedDocument
                )
                _events.tryEmit(
                    AppEvent.ShowMessage(
                        appContext.getString(R.string.convert_success_saved, output.fileName)
                    )
                )
                _events.tryEmit(
                    AppEvent.LaunchShareFile(
                        uri = output.shareUri,
                        mimeType = output.mimeType,
                        title = output.fileName
                    )
                )
            } catch (e: Exception) {
                _events.tryEmit(
                    AppEvent.ShowMessage(
                        appContext.getString(R.string.convert_failed, e.localizedMessage ?: "Error")
                    )
                )
            } finally {
                _convertingFormat.value = null
            }
        }
    }

    fun importExternalDocumentUri(
        uri: Uri,
        explicitMimeType: String? = null,
        showImportedToast: Boolean = true,
        onOpenPdf: (AttachmentEntity) -> Unit,
        onOpenOffice: (AttachmentEntity) -> Unit,
        onOpenEditor: () -> Unit
    ) {
        viewModelScope.launch {
            try {
                val mime = explicitMimeType ?: appContext.contentResolver.getType(uri)
                val displayName = resolveDisplayName(uri)
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "Imported_Document.${DocumentFormatResolver.resolveExtension("", mime)}"
                val type = DocumentFormatResolver.resolveAttachmentType(displayName, mime)
                val defaultDir = if (prefs.value.defaultDirection == TextDirPreference.RTL) "RTL" else "LTR"
                val title = displayName.substringBeforeLast('.').ifBlank { displayName }

                val note = notesRepo.createNote(
                    folderId = null,
                    direction = defaultDir,
                    title = title,
                    initialBlocks = listOf(RichBlock(type = BlockType.HEADING, text = title, bold = true))
                )
                val attachment = notesRepo.importDocumentAttachment(
                    noteId = note.id,
                    uri = uri,
                    displayName = displayName,
                    mimeType = mime
                )

                // Populate editable blocks directly for TXT files and index text for Office files
                if (type == AttachmentType.TEXT) {
                    val parsed = OfficeDocumentParser.parse(File(attachment.localPath), displayName, type)
                    val blocks = parsed.plainText.lines()
                        .map { it.trimEnd() }
                        .filter { it.isNotEmpty() }
                        .map { line -> RichBlock(type = BlockType.PARAGRAPH, text = line) }
                        .ifEmpty { listOf(RichBlock(text = "")) }
                    val updated = note.copy(
                        blocksJson = NoteSerializers.encodeBlocks(blocks),
                        plainTextIndex = parsed.plainText,
                        direction = if (DocumentFormatResolver.containsArabic(parsed.plainText)) "RTL" else "LTR"
                    )
                    notesRepo.saveNote(updated)
                    loadNoteIntoEditor(updated)
                } else {
                    if (type == AttachmentType.WORD || type == AttachmentType.EXCEL || type == AttachmentType.POWERPOINT) {
                        val parsed = runCatching {
                            OfficeDocumentParser.parse(File(attachment.localPath), displayName, type)
                        }.getOrNull()
                        if (parsed != null && parsed.plainText.isNotBlank()) {
                            notesRepo.appendOcrText(note.id, parsed.plainText.take(4000))
                        }
                    }
                    loadNoteIntoEditor(note.copy(hasPdf = type == AttachmentType.PDF))
                }

                _activeAttachment.value = attachment
                if (showImportedToast) {
                    _events.tryEmit(
                        AppEvent.ShowMessage(appContext.getString(R.string.external_imported_saved, displayName))
                    )
                }

                when (type) {
                    AttachmentType.PDF, AttachmentType.IMAGE -> onOpenPdf(attachment)
                    AttachmentType.WORD, AttachmentType.EXCEL, AttachmentType.POWERPOINT -> onOpenOffice(attachment)
                    AttachmentType.TEXT -> onOpenEditor()
                    AttachmentType.AUDIO_PLACEHOLDER -> onOpenEditor()
                }
            } catch (e: Exception) {
                _events.tryEmit(
                    AppEvent.ShowMessage(
                        appContext.getString(R.string.office_error_open) + " (${e.localizedMessage ?: ""})"
                    )
                )
            }
        }
    }

    fun attachDocumentToCurrentNote(
        uri: Uri,
        onOpenWorkspace: (AttachmentEntity) -> Unit = {}
    ) {
        val noteId = _editingNoteId.value ?: return
        viewModelScope.launch {
            try {
                val mime = appContext.contentResolver.getType(uri)
                val displayName = resolveDisplayName(uri)
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "Document"
                val att = notesRepo.importDocumentAttachment(
                    noteId = noteId,
                    uri = uri,
                    displayName = displayName,
                    mimeType = mime
                )
                _events.tryEmit(AppEvent.ShowMessage("Attached $displayName"))
                onOpenWorkspace(att)
            } catch (e: Exception) {
                _events.tryEmit(AppEvent.ShowMessage(e.localizedMessage ?: "Failed to attach file."))
            }
        }
    }

    fun requestExportBackup() {
        viewModelScope.launch {
            val json = notesRepo.exportBackupJson()
            _events.tryEmit(AppEvent.LaunchExportBackupJson("SamNotesAI_backup.json", json))
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("Cannot read selected file.")
                }
                val count = notesRepo.importBackupJson(raw)
                _events.tryEmit(
                    AppEvent.ShowMessage(appContext.getString(R.string.backup_import_ok, count))
                )
            } catch (e: Exception) {
                _events.tryEmit(
                    AppEvent.ShowMessage(
                        appContext.getString(R.string.backup_error, e.localizedMessage ?: "Error")
                    )
                )
            }
        }
    }

    fun writeTextToUri(uri: Uri, content: String) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: throw IllegalStateException("Cannot write file.")
                }
                _events.tryEmit(AppEvent.ShowMessage(appContext.getString(R.string.backup_export_ok)))
            } catch (e: Exception) {
                _events.tryEmit(
                    AppEvent.ShowMessage(
                        appContext.getString(R.string.backup_error, e.localizedMessage ?: "Error")
                    )
                )
            }
        }
    }

    fun extractApkToDownloads() {
        if (_isExtractingApk.value) return
        viewModelScope.launch {
            _isExtractingApk.value = true
            when (val res = ApkExtractor.extractToDownloads(appContext)) {
                is ApkExtractResult.Success -> {
                    _lastExtractedPath.value = res.displayPath
                    _events.tryEmit(
                        AppEvent.ShowMessage(appContext.getString(R.string.extract_apk_success, res.displayPath))
                    )
                }
                ApkExtractResult.NeedsDocumentPicker -> {
                    _events.tryEmit(AppEvent.LaunchApkCreateDocument(ApkExtractor.buildExportFileName()))
                }
                is ApkExtractResult.Error -> {
                    _events.tryEmit(AppEvent.ShowMessage(res.message))
                }
            }
            _isExtractingApk.value = false
        }
    }

    fun extractApkToDocumentUri(uri: Uri) {
        viewModelScope.launch {
            _isExtractingApk.value = true
            when (val res = ApkExtractor.extractToUri(appContext, uri)) {
                is ApkExtractResult.Success -> {
                    _lastExtractedPath.value = res.displayPath
                    _events.tryEmit(
                        AppEvent.ShowMessage(appContext.getString(R.string.extract_apk_success, res.displayPath))
                    )
                }
                is ApkExtractResult.Error -> _events.tryEmit(AppEvent.ShowMessage(res.message))
                ApkExtractResult.NeedsDocumentPicker -> Unit
            }
            _isExtractingApk.value = false
        }
    }

    fun applyVirtualDeviceToken(token: String) {
        if (applyManualDebugToken(appContext, token)) {
            _storedDebugToken.value = getStoredDebugToken(appContext)
            _appCheckMode.value = getActiveAppCheckMode(appContext)
            _events.tryEmit(AppEvent.ShowMessage(appContext.getString(R.string.ai_restart_after_token)))
        }
    }

    fun resetVirtualDeviceToken() {
        clearManualDebugToken(appContext)
        _storedDebugToken.value = getStoredDebugToken(appContext)
        _appCheckMode.value = getActiveAppCheckMode(appContext)
        _events.tryEmit(AppEvent.ShowMessage(appContext.getString(R.string.token_reset_msg)))
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
