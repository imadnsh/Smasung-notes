package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AppCheckActiveMode
import com.example.ai.applyManualDebugToken
import com.example.ai.clearManualDebugToken
import com.example.ai.getActiveAppCheckMode
import com.example.ai.getStoredDebugToken
import com.example.data.ApkExtractor
import com.example.data.AppLanguage
import com.example.data.LocaleHelper
import com.example.data.PdfReadingMode
import com.example.data.SamNotesPrefs
import com.example.data.db.AttachmentEntity
import com.example.data.db.AttachmentType
import com.example.data.db.BlockType
import com.example.data.db.InkPoint
import com.example.data.db.InkStroke
import com.example.data.db.InkTool
import com.example.data.db.NoteEntity
import com.example.data.db.NoteSerializers
import com.example.data.db.NotesRepository
import com.example.data.db.RichBlock
import com.example.data.db.SamNotesDatabase
import com.example.data.docs.DocumentConverter
import com.example.data.docs.DocumentFormatResolver
import com.example.data.docs.DocumentPayload
import com.example.data.docs.OfficeDocumentParser
import com.example.data.docs.TargetConvertFormat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.ui.MainViewModel
import com.example.ui.components.LibraryFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SamNotesRobolectricTest {

    @Test
    fun apkExtractor_usesSamNotesAiFilename() {
        val name = ApkExtractor.buildExportFileName()
        assertTrue(name.startsWith("SamNotesAI_v"))
        assertTrue(name.endsWith(".apk"))
    }

    @Test
    fun settings_defaultPdfReadingModeIsVisualPages() {
        val defaults = SamNotesPrefs()
        assertEquals(PdfReadingMode.VISION_OCR, defaults.pdfReadingMode)
    }

    @Test
    fun serializers_roundTripBlocksAndInkStrokes() {
        val blocks = listOf(
            RichBlock(type = BlockType.HEADING, text = "عنوان عربي", bold = true),
            RichBlock(type = BlockType.CHECKLIST, text = "مهمة أولى", checked = true),
            RichBlock(type = BlockType.HIGHLIGHT, text = "فقرة مظللة"),
            RichBlock(type = BlockType.BOX, text = "| A | B |")
        )
        val decodedBlocks = NoteSerializers.decodeBlocks(NoteSerializers.encodeBlocks(blocks))
        assertEquals(4, decodedBlocks.size)
        assertEquals(BlockType.HEADING, decodedBlocks[0].type)
        assertEquals("عنوان عربي", decodedBlocks[0].text)
        assertTrue(decodedBlocks[1].checked)
        assertEquals(BlockType.BOX, decodedBlocks[3].type)

        val strokes = listOf(
            InkStroke(
                tool = InkTool.MARKER,
                colorArgb = 0xFFFF5B5BL,
                strokeWidth = 12f,
                alpha = 0.5f,
                points = listOf(InkPoint(0.1f, 0.2f, 0.8f), InkPoint(0.8f, 0.7f, 1.0f))
            )
        )
        val decodedStrokes = NoteSerializers.decodeStrokes(NoteSerializers.encodeStrokes(strokes))
        assertEquals(1, decodedStrokes.size)
        assertEquals(InkTool.MARKER, decodedStrokes[0].tool)
        assertEquals(2, decodedStrokes[0].points.size)
    }

    @Test
    fun repository_startsCleanWithoutDemosAndCleansLegacySeedsPreservingUserNotes() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = SamNotesDatabase.getInstance(app)
        val repo = NotesRepository(app, db)

        // Reset migration flag and plant a leftover demo note + a real user note
        app.getSharedPreferences("samnotes_migrations", Context.MODE_PRIVATE)
            .edit().clear().commit()
        db.noteDao().upsert(
            NoteEntity(
                id = "note_seed_quality",
                title = "Demo",
                blocksJson = "[]",
                plainTextIndex = "demo",
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        val realUserNote = repo.createNote(
            title = "ملاحظة المستخدم الحقيقية",
            initialBlocks = listOf(RichBlock(text = "محتوى خاص بالمستخدم"))
        )

        repo.ensureDefaultFolderAndCleanDemos()

        val folders = repo.foldersFlow.first()
        val notes = repo.activeNotesFlow.first()
        assertTrue(folders.any { it.isDefault })
        assertTrue(notes.none { it.id.startsWith("note_seed_") })
        assertEquals(1, notes.size)
        assertEquals(realUserNote.id, notes.first().id)

        // Verify folder CRUD, pin, touchNoteOpened, recycle bin, restore, and JSON backup
        val folder = repo.createFolder("مشاريعي")
        repo.moveNoteToFolder(realUserNote.id, folder.id)
        repo.setNotePinned(realUserNote.id, true)
        assertTrue(repo.getNoteById(realUserNote.id)!!.isPinned)

        val beforeTouch = repo.getNoteById(realUserNote.id)!!.updatedAt
        Thread.sleep(10)
        repo.touchNoteOpened(realUserNote.id)
        assertTrue(repo.getNoteById(realUserNote.id)!!.updatedAt >= beforeTouch)

        repo.softDeleteNote(realUserNote.id)
        assertEquals(0, repo.activeNotesFlow.first().size)
        assertEquals(1, repo.deletedNotesFlow.first().size)

        repo.restoreNote(realUserNote.id)
        assertEquals(1, repo.activeNotesFlow.first().size)

        val backupJson = repo.exportBackupJson()
        assertTrue(backupJson.contains("SamNotes AI"))
        assertTrue(backupJson.contains("ملاحظة المستخدم الحقيقية"))
        val imported = repo.importBackupJson(backupJson)
        assertEquals(1, imported)

        repo.renameFolder(folder, "عملي")
        assertTrue(repo.foldersFlow.first().any { it.name == "عملي" })
        repo.deleteFolder(folder.id)
        assertNull(repo.getNoteById(realUserNote.id)!!.folderId)

        repo.softDeleteNote(realUserNote.id)
        repo.emptyRecycleBin()
        assertEquals(0, repo.deletedNotesFlow.first().size)
    }

    @Test
    fun documentFormatResolver_detectsAllOfficeAndArabicFormats() {
        assertEquals(AttachmentType.PDF, DocumentFormatResolver.resolveAttachmentType("doc.pdf", null))
        assertEquals(AttachmentType.WORD, DocumentFormatResolver.resolveAttachmentType("report.docx", null))
        assertEquals(AttachmentType.WORD, DocumentFormatResolver.resolveAttachmentType("legacy.doc", null))
        assertEquals(AttachmentType.EXCEL, DocumentFormatResolver.resolveAttachmentType("sheet.xlsx", null))
        assertEquals(AttachmentType.EXCEL, DocumentFormatResolver.resolveAttachmentType("table.csv", null))
        assertEquals(AttachmentType.POWERPOINT, DocumentFormatResolver.resolveAttachmentType("deck.pptx", null))
        assertEquals(AttachmentType.POWERPOINT, DocumentFormatResolver.resolveAttachmentType("old.ppt", null))
        assertEquals(AttachmentType.TEXT, DocumentFormatResolver.resolveAttachmentType("notes.txt", null))
        assertTrue(DocumentFormatResolver.containsArabic("ملخص إدارة المشاريع"))
        assertFalse(DocumentFormatResolver.containsArabic("Project Summary 2026"))
    }

    @Test
    fun converterAndParser_roundTripDocxXlsxAndPptx() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val sourceText = "# خطة العمل\n• زيادة المبيعات\n• تحسين الخدمة"

        val docxOut = DocumentConverter.convertAndSaveToDownloads(
            context = app,
            title = "خطة",
            targetFormat = TargetConvertFormat.WORD,
            plainText = sourceText
        )
        val docxFile = File(app.cacheDir, "exports/${docxOut.fileName}")
        assertTrue(docxFile.exists() && docxFile.length() > 0)
        val parsedDocx = OfficeDocumentParser.parse(docxFile, docxOut.fileName, AttachmentType.WORD)
        assertTrue(parsedDocx.payload is DocumentPayload.Word)
        assertTrue(parsedDocx.plainText.contains("زيادة المبيعات"))

        val xlsxOut = DocumentConverter.convertAndSaveToDownloads(
            context = app,
            title = "جدول",
            targetFormat = TargetConvertFormat.EXCEL,
            plainText = "البند,القيمة\nالإيراد,500"
        )
        val xlsxFile = File(app.cacheDir, "exports/${xlsxOut.fileName}")
        assertTrue(xlsxFile.exists() && xlsxFile.length() > 0)
        val parsedXlsx = OfficeDocumentParser.parse(xlsxFile, xlsxOut.fileName, AttachmentType.EXCEL)
        assertTrue(parsedXlsx.payload is DocumentPayload.Excel)
        assertTrue(parsedXlsx.plainText.contains("500"))

        val pptxOut = DocumentConverter.convertAndSaveToDownloads(
            context = app,
            title = "عرض",
            targetFormat = TargetConvertFormat.POWERPOINT,
            plainText = sourceText
        )
        val pptxFile = File(app.cacheDir, "exports/${pptxOut.fileName}")
        assertTrue(pptxFile.exists() && pptxFile.length() > 0)
        val parsedPptx = OfficeDocumentParser.parse(pptxFile, pptxOut.fileName, AttachmentType.POWERPOINT)
        assertTrue(parsedPptx.payload is DocumentPayload.PowerPoint)
        assertTrue(parsedPptx.plainText.contains("تحسين الخدمة"))
    }

    @Test
    fun appCheckConfig_trimsQuotesOnManualDebugTokenAndResetsCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertFalse(applyManualDebugToken(app, "   \"\"  "))
        assertTrue(applyManualDebugToken(app, "  \"test-token-123\"  "))
        assertEquals("test-token-123", getStoredDebugToken(app))
        assertEquals(AppCheckActiveMode.DEBUG_TOKEN, getActiveAppCheckMode(app))
        clearManualDebugToken(app)
        assertNull(getStoredDebugToken(app))
    }

    @Test
    fun mainActivity_localizedContextPreservesActivityAncestry() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        val wrapped = LocaleHelper.localizedContext(activity, AppLanguage.ARABIC)
        var current: Context? = wrapped
        var foundActivity = false
        while (current is android.content.ContextWrapper) {
            if (current === activity) {
                foundActivity = true
                break
            }
            current = current.baseContext
        }
        assertTrue("Expected wrapped Context to retain Activity ancestry", foundActivity)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun openedFilesFilter_excludesPlainNotesAndSortsMostRecentlyOpenedFirst() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val store = ViewModelStore()
        try {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val db = SamNotesDatabase.getInstance(app)
            val repo = NotesRepository(app, db)

            val plainNote = repo.createNote(title = "ملاحظة عادية بدون ملف")
            val firstFileNote = repo.createNote(title = "ملف أول")
            Thread.sleep(15)
            val secondFileNote = repo.createNote(title = "ملف ثاني")

            db.attachmentDao().upsert(
                AttachmentEntity(
                    id = "att_first",
                    noteId = firstFileNote.id,
                    type = AttachmentType.PDF.name,
                    localPath = "/tmp/first.pdf",
                    displayName = "first.pdf"
                )
            )
            db.attachmentDao().upsert(
                AttachmentEntity(
                    id = "att_second",
                    noteId = secondFileNote.id,
                    type = AttachmentType.POWERPOINT.name,
                    localPath = "/tmp/second.pptx",
                    displayName = "second.pptx"
                )
            )

            val vm = ViewModelProvider(
                store,
                ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            )[MainViewModel::class.java]
            vm.selectFilter(LibraryFilter.OpenedFiles)

            val initialOpened = withContext(Dispatchers.IO) {
                vm.filteredNotes.first { list ->
                    list.any { it.id == firstFileNote.id } && list.any { it.id == secondFileNote.id }
                }
            }
            assertFalse(initialOpened.any { it.id == plainNote.id })
            val initialIds = initialOpened.map { it.id }
            assertTrue(initialIds.indexOf(secondFileNote.id) < initialIds.indexOf(firstFileNote.id))
            assertTrue(vm.openedFilesCount.first { it >= 2 } >= 2)

            // Opening the older file promotes it to the top of Opened files
            Thread.sleep(20)
            repo.touchNoteOpened(firstFileNote.id)
            val reordered = withContext(Dispatchers.IO) {
                vm.filteredNotes.first { list ->
                    val ids = list.map { it.id }
                    ids.contains(firstFileNote.id) &&
                        ids.contains(secondFileNote.id) &&
                        ids.indexOf(firstFileNote.id) < ids.indexOf(secondFileNote.id)
                }
            }
            val reorderedIds = reordered.map { it.id }
            assertTrue(reorderedIds.indexOf(firstFileNote.id) < reorderedIds.indexOf(secondFileNote.id))
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}
