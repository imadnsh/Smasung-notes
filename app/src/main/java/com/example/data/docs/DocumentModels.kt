package com.example.data.docs

import android.net.Uri
import com.example.data.db.AttachmentType
import java.util.Locale

enum class TargetConvertFormat(
    val extension: String,
    val mimeType: String,
    val displayLabel: String
) {
    WORD(
        extension = "docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        displayLabel = "Word (.docx)"
    ),
    POWERPOINT(
        extension = "pptx",
        mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        displayLabel = "PowerPoint (.pptx)"
    ),
    EXCEL(
        extension = "xlsx",
        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        displayLabel = "Excel (.xlsx)"
    ),
    PDF(
        extension = "pdf",
        mimeType = "application/pdf",
        displayLabel = "PDF (.pdf)"
    )
}

sealed interface WordElement {
    data class Paragraph(
        val text: String,
        val headingLevel: Int = 0, // 0=body, 1..3=heading
        val isBullet: Boolean = false,
        val isBold: Boolean = false,
        val isItalic: Boolean = false
    ) : WordElement

    data class Table(
        val rows: List<List<String>>
    ) : WordElement
}

data class ExcelSheetData(
    val name: String,
    val rows: List<List<String>>
)

data class PowerPointSlideData(
    val index: Int,
    val title: String,
    val bodyLines: List<String>,
    val tableRows: List<List<String>> = emptyList(),
    val speakerNotes: String = "",
    val imageBytesList: List<ByteArray> = emptyList()
)

sealed interface DocumentPayload {
    data class Word(val elements: List<WordElement>) : DocumentPayload
    data class Excel(val sheets: List<ExcelSheetData>) : DocumentPayload
    data class PowerPoint(val slides: List<PowerPointSlideData>) : DocumentPayload
}

data class ParsedDocument(
    val title: String,
    val format: AttachmentType,
    val plainText: String,
    val payload: DocumentPayload,
    val legacyExtensionWarning: String? = null
)

data class ConversionOutput(
    val format: TargetConvertFormat,
    val fileName: String,
    val savedDisplayPath: String,
    val shareUri: Uri,
    val mimeType: String
)

object DocumentFormatResolver {

    fun extensionOf(displayName: String): String {
        val clean = displayName.substringBefore('?').substringBefore('#')
        val idx = clean.lastIndexOf('.')
        if (idx < 0 || idx == clean.lastIndex) return ""
        return clean.substring(idx + 1).lowercase(Locale.ROOT)
    }

    fun resolveAttachmentType(displayName: String, mimeType: String?): AttachmentType {
        val ext = extensionOf(displayName)
        val mime = mimeType.orEmpty().lowercase(Locale.ROOT)

        return when {
            ext == "pdf" || mime == "application/pdf" -> AttachmentType.PDF
            ext in setOf("docx", "doc", "rtf") ||
                mime.contains("wordprocessingml") ||
                mime == "application/msword" ||
                mime.endsWith("/rtf") -> AttachmentType.WORD
            ext in setOf("xlsx", "xls", "csv", "tsv") ||
                mime.contains("spreadsheetml") ||
                mime == "application/vnd.ms-excel" ||
                mime == "text/csv" ||
                mime == "text/comma-separated-values" ||
                mime == "text/tab-separated-values" -> AttachmentType.EXCEL
            ext in setOf("pptx", "ppt") ||
                mime.contains("presentationml") ||
                mime == "application/vnd.ms-powerpoint" -> AttachmentType.POWERPOINT
            ext in setOf("txt", "md", "log") || mime.startsWith("text/") -> AttachmentType.TEXT
            mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp") -> AttachmentType.IMAGE
            else -> AttachmentType.TEXT
        }
    }

    fun resolveExtension(displayName: String, mimeType: String?): String {
        val fromName = extensionOf(displayName)
        if (fromName.isNotEmpty() && fromName.length <= 5) return fromName
        return when (resolveAttachmentType(displayName, mimeType)) {
            AttachmentType.PDF -> "pdf"
            AttachmentType.WORD -> "docx"
            AttachmentType.EXCEL -> "xlsx"
            AttachmentType.POWERPOINT -> "pptx"
            AttachmentType.IMAGE -> "png"
            AttachmentType.TEXT, AttachmentType.AUDIO_PLACEHOLDER -> "txt"
        }
    }

    fun containsArabic(text: String): Boolean {
        for (ch in text) {
            if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\uFB50'..'\uFEFF') {
                return true
            }
        }
        return false
    }

    fun sanitizeBaseFileName(raw: String, fallback: String = "SamNotes_Document"): String {
        val withoutExt = raw.substringBeforeLast('.')
        val cleaned = withoutExt
            .replace(Regex("[\\\\/:*?\"<>|]+"), "_")
            .trim()
            .take(48)
        return cleaned.ifBlank { fallback }
    }
}
