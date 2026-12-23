package com.example.data.db

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class NotesRepository(
    private val context: Context,
    private val db: SamNotesDatabase = SamNotesDatabase.getInstance(context)
) {
    private val folderDao = db.folderDao()
    private val noteDao = db.noteDao()
    private val attachmentDao = db.attachmentDao()

    val foldersFlow: Flow<List<FolderEntity>> = folderDao.observeAll()
    val activeNotesFlow: Flow<List<NoteEntity>> = noteDao.observeActive()
    val deletedNotesFlow: Flow<List<NoteEntity>> = noteDao.observeDeleted()
    val allAttachmentsFlow: Flow<List<AttachmentEntity>> = attachmentDao.observeAll()

    fun observeAttachments(noteId: String): Flow<List<AttachmentEntity>> =
        attachmentDao.observeForNote(noteId)

    suspend fun touchNoteOpened(noteId: String) {
        noteDao.touchUpdatedAt(noteId, System.currentTimeMillis())
    }

    suspend fun getNoteById(noteId: String): NoteEntity? = noteDao.getById(noteId)

    suspend fun getAttachmentsForNote(noteId: String): List<AttachmentEntity> =
        attachmentDao.getForNote(noteId)

    suspend fun ensureDefaultFolderAndCleanDemos() = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("samnotes_migrations", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("demos_removed_v1", false)) {
            val demoNoteIds = listOf("note_seed_quality", "note_seed_ink", "note_seed_ocr_guide")
            for (demoId in demoNoteIds) {
                val atts = attachmentDao.getForNote(demoId)
                atts.forEach { att -> runCatching { File(att.localPath).delete() } }
                attachmentDao.deleteForNote(demoId)
                noteDao.deletePermanently(demoId)
            }
            // Remove any leftover sample/test PDF attachments and files
            val leftoverAtts = attachmentDao.getAll().filter {
                it.id == "att_seed_sample_pdf" ||
                    it.id.startsWith("att_test_pdf_") ||
                    it.displayName == "SamNotes_Test_Quality_Guide.pdf"
            }
            leftoverAtts.forEach { att ->
                runCatching { File(att.localPath).delete() }
                attachmentDao.deleteById(att.id)
                val remainingPdfs = attachmentDao.getForNote(att.noteId)
                    .any { it.type == AttachmentType.PDF.name }
                noteDao.getById(att.noteId)?.let { note ->
                    noteDao.upsert(note.copy(hasPdf = remainingPdfs))
                }
            }
            // Remove demo folder only if no user notes remain inside it
            val remainingInWorkFolder = noteDao.getAll().any { it.folderId == "folder_work_quality" }
            if (!remainingInWorkFolder) {
                folderDao.deleteById("folder_work_quality")
            }
            // Clean any orphaned test_pdf_*.pdf files in internal storage
            File(context.filesDir, "attachments").listFiles()?.forEach { f ->
                if (f.name.startsWith("test_pdf_") || f.name.startsWith("att_seed_sample_pdf")) {
                    runCatching { f.delete() }
                }
            }
            prefs.edit().putBoolean("demos_removed_v1", true).apply()
        }

        if (folderDao.count() == 0) {
            folderDao.upsert(
                FolderEntity(
                    id = "folder_screen_off",
                    name = "ملاحظات الشاشة المطفأة",
                    isDefault = true,
                    sortOrder = 0,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun createFolder(name: String): FolderEntity {
        val trimmed = name.trim()
        val folder = FolderEntity(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            isDefault = false,
            sortOrder = folderDao.count() + 1,
            createdAt = System.currentTimeMillis()
        )
        folderDao.upsert(folder)
        return folder
    }

    suspend fun renameFolder(folder: FolderEntity, newName: String) {
        folderDao.update(folder.copy(name = newName.trim()))
    }

    suspend fun deleteFolder(folderId: String) {
        noteDao.clearFolder(folderId)
        folderDao.deleteById(folderId)
    }

    suspend fun createNote(
        folderId: String? = null,
        direction: String = "RTL",
        title: String = "",
        initialBlocks: List<RichBlock> = listOf(RichBlock())
    ): NoteEntity {
        val now = System.currentTimeMillis()
        val note = NoteEntity(
            id = UUID.randomUUID().toString(),
            folderId = folderId,
            title = title,
            blocksJson = NoteSerializers.encodeBlocks(initialBlocks),
            plainTextIndex = NoteSerializers.blocksToPlainText(initialBlocks),
            direction = direction,
            createdAt = now,
            updatedAt = now
        )
        noteDao.upsert(note)
        return note
    }

    suspend fun saveNote(note: NoteEntity) {
        val blocks = NoteSerializers.decodeBlocks(note.blocksJson)
        val updated = note.copy(
            plainTextIndex = NoteSerializers.blocksToPlainText(blocks),
            updatedAt = System.currentTimeMillis()
        )
        noteDao.upsert(updated)
    }

    suspend fun softDeleteNote(noteId: String) {
        val now = System.currentTimeMillis()
        noteDao.softDelete(noteId, deletedAt = now, now = now)
    }

    suspend fun restoreNote(noteId: String) {
        noteDao.restore(noteId, now = System.currentTimeMillis())
    }

    suspend fun deleteNotePermanently(noteId: String) = withContext(Dispatchers.IO) {
        val attachments = attachmentDao.getForNote(noteId)
        attachments.forEach { att ->
            runCatching { File(att.localPath).delete() }
        }
        attachmentDao.deleteForNote(noteId)
        noteDao.deletePermanently(noteId)
    }

    suspend fun emptyRecycleBin() = withContext(Dispatchers.IO) {
        val all = noteDao.getAll().filter { it.deletedAt != null }
        all.forEach { note ->
            val attachments = attachmentDao.getForNote(note.id)
            attachments.forEach { att ->
                runCatching { File(att.localPath).delete() }
            }
            attachmentDao.deleteForNote(note.id)
        }
        noteDao.emptyRecycleBin()
    }

    suspend fun moveNoteToFolder(noteId: String, folderId: String?) {
        noteDao.moveToFolder(noteId, folderId, now = System.currentTimeMillis())
    }

    suspend fun setNotePinned(noteId: String, pinned: Boolean) {
        noteDao.setPinned(noteId, pinned, now = System.currentTimeMillis())
    }

    suspend fun appendOcrText(noteId: String, text: String) {
        val existing = noteDao.getById(noteId) ?: return
        val mergedOcr = listOf(existing.ocrTextIndex, text)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        noteDao.upsert(existing.copy(ocrTextIndex = mergedOcr, updatedAt = System.currentTimeMillis()))
    }

    suspend fun copyAttachmentIntoPrivateStorage(
        noteId: String,
        uri: Uri,
        isPdf: Boolean,
        displayName: String
    ): AttachmentEntity = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val ext = if (isPdf) "pdf" else "img"
        val id = UUID.randomUUID().toString()
        val destFile = File(dir, "${id}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        } ?: throw IllegalStateException("Could not read selected file.")

        val pageCount = if (isPdf) {
            runCatching {
                ParcelFileDescriptor.open(destFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer -> renderer.pageCount }
                }
            }.getOrDefault(1)
        } else {
            1
        }

        val entity = AttachmentEntity(
            id = id,
            noteId = noteId,
            type = if (isPdf) AttachmentType.PDF.name else AttachmentType.IMAGE.name,
            localPath = destFile.absolutePath,
            displayName = displayName.ifBlank { if (isPdf) "Document.pdf" else "Image.png" },
            pageCount = pageCount,
            createdAt = System.currentTimeMillis()
        )
        attachmentDao.upsert(entity)

        noteDao.getById(noteId)?.let { note ->
            noteDao.upsert(
                note.copy(
                    hasPdf = note.hasPdf || isPdf,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        entity
    }

    suspend fun importDocumentAttachment(
        noteId: String,
        uri: Uri,
        displayName: String,
        mimeType: String?
    ): AttachmentEntity = withContext(Dispatchers.IO) {
        val type = com.example.data.docs.DocumentFormatResolver.resolveAttachmentType(displayName, mimeType)
        val ext = com.example.data.docs.DocumentFormatResolver.resolveExtension(displayName, mimeType)
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val id = UUID.randomUUID().toString()
        val destFile = File(dir, "$id.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        } ?: throw IllegalStateException("Could not read selected file.")

        val pageCount = when (type) {
            AttachmentType.PDF -> runCatching {
                ParcelFileDescriptor.open(destFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer -> renderer.pageCount }
                }
            }.getOrDefault(1)
            else -> 1
        }

        val entity = AttachmentEntity(
            id = id,
            noteId = noteId,
            type = type.name,
            localPath = destFile.absolutePath,
            displayName = displayName.ifBlank { "Document.$ext" },
            pageCount = pageCount,
            createdAt = System.currentTimeMillis()
        )
        attachmentDao.upsert(entity)

        // Update search index / note badge
        noteDao.getById(noteId)?.let { note ->
            noteDao.upsert(
                note.copy(
                    hasPdf = note.hasPdf || type == AttachmentType.PDF,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        entity
    }

    suspend fun saveBitmapAttachment(
        noteId: String,
        bitmap: android.graphics.Bitmap,
        displayName: String = "Camera_Scan.png"
    ): AttachmentEntity = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val id = UUID.randomUUID().toString()
        val destFile = File(dir, "$id.png")
        destFile.outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, out)
        }
        val entity = AttachmentEntity(
            id = id,
            noteId = noteId,
            type = AttachmentType.IMAGE.name,
            localPath = destFile.absolutePath,
            displayName = displayName,
            pageCount = 1,
            createdAt = System.currentTimeMillis()
        )
        attachmentDao.upsert(entity)
        noteDao.touchUpdatedAt(noteId, System.currentTimeMillis())
        entity
    }

    suspend fun removeAttachment(attachment: AttachmentEntity) = withContext(Dispatchers.IO) {
        runCatching { File(attachment.localPath).delete() }
        attachmentDao.deleteById(attachment.id)
        val remainingPdfs = attachmentDao.getForNote(attachment.noteId)
            .any { it.type == AttachmentType.PDF.name }
        noteDao.getById(attachment.noteId)?.let { note ->
            noteDao.upsert(note.copy(hasPdf = remainingPdfs, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val folders = folderDao.getAll()
        val notes = noteDao.getAll()
        val root = JSONObject()
        root.put("app", "SamNotes AI")
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val foldersArr = JSONArray()
        for (f in folders) {
            foldersArr.put(
                JSONObject().apply {
                    put("id", f.id)
                    put("name", f.name)
                    put("isDefault", f.isDefault)
                    put("sortOrder", f.sortOrder)
                    put("createdAt", f.createdAt)
                }
            )
        }
        root.put("folders", foldersArr)

        val notesArr = JSONArray()
        for (n in notes) {
            notesArr.put(
                JSONObject().apply {
                    put("id", n.id)
                    put("folderId", n.folderId ?: JSONObject.NULL)
                    put("title", n.title)
                    put("blocksJson", n.blocksJson)
                    put("plainTextIndex", n.plainTextIndex)
                    put("ocrTextIndex", n.ocrTextIndex)
                    put("inkStrokesJson", n.inkStrokesJson)
                    put("direction", n.direction)
                    put("fontSizeSp", n.fontSizeSp.toDouble())
                    put("isPinned", n.isPinned)
                    put("deletedAt", n.deletedAt ?: JSONObject.NULL)
                    put("hasPdf", n.hasPdf)
                    put("createdAt", n.createdAt)
                    put("updatedAt", n.updatedAt)
                }
            )
        }
        root.put("notes", notesArr)
        root.toString(2)
    }

    suspend fun importBackupJson(rawJson: String): Int = withContext(Dispatchers.IO) {
        val root = JSONObject(rawJson)
        val foldersArr = root.optJSONArray("folders") ?: JSONArray()
        val folders = ArrayList<FolderEntity>(foldersArr.length())
        for (i in 0 until foldersArr.length()) {
            val f = foldersArr.getJSONObject(i)
            folders.add(
                FolderEntity(
                    id = f.optString("id", UUID.randomUUID().toString()),
                    name = f.optString("name", "Folder"),
                    isDefault = f.optBoolean("isDefault", false),
                    sortOrder = f.optInt("sortOrder", i),
                    createdAt = f.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
        if (folders.isNotEmpty()) {
            folderDao.upsertAll(folders)
        }

        val notesArr = root.optJSONArray("notes") ?: JSONArray()
        val notes = ArrayList<NoteEntity>(notesArr.length())
        for (i in 0 until notesArr.length()) {
            val n = notesArr.getJSONObject(i)
            val blocksJson = n.optString("blocksJson", "[]")
            val deletedVal = if (n.isNull("deletedAt")) null else n.optLong("deletedAt")
            val folderVal = if (n.isNull("folderId")) null else n.optString("folderId")
            notes.add(
                NoteEntity(
                    id = n.optString("id", UUID.randomUUID().toString()),
                    folderId = folderVal,
                    title = n.optString("title", ""),
                    blocksJson = blocksJson,
                    plainTextIndex = n.optString(
                        "plainTextIndex",
                        NoteSerializers.blocksToPlainText(NoteSerializers.decodeBlocks(blocksJson))
                    ),
                    ocrTextIndex = n.optString("ocrTextIndex", ""),
                    inkStrokesJson = n.optString("inkStrokesJson", "[]"),
                    direction = n.optString("direction", "RTL"),
                    fontSizeSp = n.optDouble("fontSizeSp", 16.0).toFloat(),
                    isPinned = n.optBoolean("isPinned", false),
                    deletedAt = deletedVal,
                    hasPdf = n.optBoolean("hasPdf", false),
                    createdAt = n.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = n.optLong("updatedAt", System.currentTimeMillis())
                )
            )
        }
        if (notes.isNotEmpty()) {
            noteDao.upsertAll(notes)
        }
        notes.size
    }

    fun exportSingleNoteJson(note: NoteEntity): String {
        return JSONObject().apply {
            put("title", note.title)
            put("direction", note.direction)
            put("updatedAt", note.updatedAt)
            put("plainText", note.plainTextIndex)
            put("ocrText", note.ocrTextIndex)
            put("blocks", JSONArray(note.blocksJson))
            put("inkStrokes", JSONArray(note.inkStrokesJson))
        }.toString(2)
    }
}
