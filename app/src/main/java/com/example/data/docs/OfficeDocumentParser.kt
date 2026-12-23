package com.example.data.docs

import android.util.Xml
import com.example.data.db.AttachmentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.ZipFile

/**
 * Pure-Kotlin, zero-bloat parser for:
 * - Modern OOXML: .docx, .xlsx, .pptx
 * - Plain / tabular / rich text: .txt, .csv, .tsv, .rtf
 * - Legacy binary desktop formats: .doc, .xls, .ppt (best-effort offline stream text recovery)
 */
object OfficeDocumentParser {

    suspend fun parse(file: File, displayName: String, type: AttachmentType): ParsedDocument =
        withContext(Dispatchers.IO) {
            val ext = DocumentFormatResolver.extensionOf(displayName)
                .ifBlank { DocumentFormatResolver.extensionOf(file.name) }
            val title = displayName.substringBeforeLast('.').ifBlank { displayName }

            when (type) {
                AttachmentType.WORD -> when {
                    ext == "rtf" -> parseRtf(file, title)
                    ext == "doc" || !isZipArchive(file) -> parseLegacyBinary(file, title, AttachmentType.WORD, ext.ifBlank { "doc" })
                    else -> parseDocx(file, title)
                }
                AttachmentType.EXCEL -> when {
                    ext == "csv" -> parseDelimitedTable(file, title, ',')
                    ext == "tsv" -> parseDelimitedTable(file, title, '\t')
                    ext == "xls" || !isZipArchive(file) -> parseLegacyBinary(file, title, AttachmentType.EXCEL, ext.ifBlank { "xls" })
                    else -> parseXlsx(file, title)
                }
                AttachmentType.POWERPOINT -> when {
                    ext == "ppt" || !isZipArchive(file) -> parseLegacyBinary(file, title, AttachmentType.POWERPOINT, ext.ifBlank { "ppt" })
                    else -> parsePptx(file, title)
                }
                else -> parsePlainText(file, title)
            }
        }

    private fun isZipArchive(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        return runCatching {
            file.inputStream().use { input ->
                val b = ByteArray(4)
                val read = input.read(b)
                read == 4 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    // ─────────────────────────────── DOCX ───────────────────────────────

    private fun parseDocx(file: File, title: String): ParsedDocument {
        val elements = mutableListOf<WordElement>()
        val plain = StringBuilder()

        ZipFile(file).use { zip ->
            val docEntry = zip.getEntry("word/document.xml")
                ?: return parseLegacyBinary(file, title, AttachmentType.WORD, "docx")

            zip.getInputStream(docEntry).use { stream ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(stream, "UTF-8")

                var inParagraph = false
                var inTable = false
                var inRow = false
                var inCell = false
                var inText = false
                var inPStyle = false

                var currentParaText = StringBuilder()
                var currentHeading = 0
                var currentBullet = false
                var currentBold = false
                var currentItalic = false

                var currentTableRows = mutableListOf<MutableList<String>>()
                var currentRow = mutableListOf<String>()
                var currentCellText = StringBuilder()

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val name = parser.name.orEmpty().substringAfterLast(':')
                    when (event) {
                        XmlPullParser.START_TAG -> when (name) {
                            "tbl" -> {
                                inTable = true
                                currentTableRows = mutableListOf()
                            }
                            "tr" -> if (inTable) {
                                inRow = true
                                currentRow = mutableListOf()
                            }
                            "tc" -> if (inRow) {
                                inCell = true
                                currentCellText = StringBuilder()
                            }
                            "p" -> {
                                inParagraph = true
                                currentParaText = StringBuilder()
                                currentHeading = 0
                                currentBullet = false
                                currentBold = false
                                currentItalic = false
                            }
                            "pStyle" -> {
                                val styleVal = parser.getAttributeValue(null, "w:val")
                                    ?: parser.getAttributeValue(null, "val")
                                    ?: ""
                                val low = styleVal.lowercase()
                                if (low.contains("heading1") || low.contains("title")) currentHeading = 1
                                else if (low.contains("heading2") || low.contains("subtitle")) currentHeading = 2
                                else if (low.contains("heading")) currentHeading = 3
                                else if (low.contains("list")) currentBullet = true
                                inPStyle = true
                            }
                            "numPr" -> currentBullet = true
                            "b" -> if (inParagraph) currentBold = true
                            "i" -> if (inParagraph) currentItalic = true
                            "t" -> if (inParagraph) inText = true
                            "tab" -> if (inParagraph) {
                                if (inCell) currentCellText.append('\t') else currentParaText.append('\t')
                            }
                            "br" -> if (inParagraph) {
                                if (inCell) currentCellText.append('\n') else currentParaText.append('\n')
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (inText) {
                                val txt = parser.text.orEmpty()
                                if (inCell) currentCellText.append(txt)
                                else currentParaText.append(txt)
                            }
                        }
                        XmlPullParser.END_TAG -> when (name) {
                            "t" -> inText = false
                            "pStyle" -> inPStyle = false
                            "p" -> {
                                if (inCell) {
                                    if (currentCellText.isNotEmpty() && !currentCellText.endsWith("\n")) {
                                        currentCellText.append(' ')
                                    }
                                } else {
                                    val txt = currentParaText.toString().trim()
                                    if (txt.isNotEmpty()) {
                                        elements.add(
                                            WordElement.Paragraph(
                                                text = txt,
                                                headingLevel = currentHeading,
                                                isBullet = currentBullet,
                                                isBold = currentBold || currentHeading > 0,
                                                isItalic = currentItalic
                                            )
                                        )
                                        plain.appendLine(
                                            when {
                                                currentHeading > 0 -> "# $txt"
                                                currentBullet -> "• $txt"
                                                else -> txt
                                            }
                                        )
                                    }
                                }
                                inParagraph = false
                                inPStyle = false
                            }
                            "tc" -> if (inRow) {
                                currentRow.add(currentCellText.toString().trim())
                                inCell = false
                            }
                            "tr" -> if (inTable) {
                                if (currentRow.any { it.isNotEmpty() }) {
                                    currentTableRows.add(currentRow)
                                }
                                inRow = false
                            }
                            "tbl" -> {
                                if (currentTableRows.isNotEmpty()) {
                                    elements.add(WordElement.Table(currentTableRows))
                                    currentTableRows.forEach { row ->
                                        plain.appendLine(row.joinToString(" | "))
                                    }
                                }
                                inTable = false
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }

        if (elements.isEmpty()) {
            elements.add(WordElement.Paragraph(text = "", headingLevel = 0))
        }
        return ParsedDocument(
            title = title,
            format = AttachmentType.WORD,
            plainText = plain.toString().trim(),
            payload = DocumentPayload.Word(elements)
        )
    }

    // ─────────────────────────────── XLSX ───────────────────────────────

    private fun parseXlsx(file: File, title: String): ParsedDocument {
        val sheets = mutableListOf<ExcelSheetData>()
        val plain = StringBuilder()

        ZipFile(file).use { zip ->
            val sharedStrings = readSharedStrings(zip)
            val sheetNames = readWorkbookSheetNames(zip)

            val sheetEntries = zip.entries().asSequence()
                .filter { it.name.startsWith("xl/worksheets/sheet") && it.name.endsWith(".xml") }
                .sortedBy { entry ->
                    entry.name.substringAfter("sheet").substringBefore(".xml").toIntOrNull() ?: 999
                }
                .toList()

            sheetEntries.forEachIndexed { idx, entry ->
                val rows = zip.getInputStream(entry).use { stream ->
                    parseWorksheetRows(stream, sharedStrings)
                }
                val sheetName = sheetNames.getOrNull(idx) ?: "Sheet ${idx + 1}"
                sheets.add(ExcelSheetData(name = sheetName, rows = rows))
                plain.appendLine("## $sheetName")
                rows.take(200).forEach { row ->
                    plain.appendLine(row.joinToString(" | "))
                }
                plain.appendLine()
            }
        }

        if (sheets.isEmpty()) {
            sheets.add(ExcelSheetData(name = "Sheet 1", rows = emptyList()))
        }

        return ParsedDocument(
            title = title,
            format = AttachmentType.EXCEL,
            plainText = plain.toString().trim(),
            payload = DocumentPayload.Excel(sheets)
        )
    }

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val result = mutableListOf<String>()
        zip.getInputStream(entry).use { stream ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(stream, "UTF-8")

            var inSi = false
            var inT = false
            val sb = StringBuilder()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val name = parser.name.orEmpty().substringAfterLast(':')
                when (event) {
                    XmlPullParser.START_TAG -> when (name) {
                        "si" -> {
                            inSi = true
                            sb.clear()
                        }
                        "t" -> if (inSi) inT = true
                    }
                    XmlPullParser.TEXT -> if (inT) sb.append(parser.text.orEmpty())
                    XmlPullParser.END_TAG -> when (name) {
                        "t" -> inT = false
                        "si" -> {
                            result.add(sb.toString())
                            inSi = false
                        }
                    }
                }
                event = parser.next()
            }
        }
        return result
    }

    private fun readWorkbookSheetNames(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/workbook.xml") ?: return emptyList()
        val names = mutableListOf<String>()
        zip.getInputStream(entry).use { stream ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(stream, "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG &&
                    parser.name.orEmpty().substringAfterLast(':') == "sheet"
                ) {
                    val sheetName = parser.getAttributeValue(null, "name")
                    if (!sheetName.isNullOrBlank()) names.add(sheetName)
                }
                event = parser.next()
            }
        }
        return names
    }

    private fun parseWorksheetRows(stream: InputStream, sharedStrings: List<String>): List<List<String>> {
        val rawRows = mutableListOf<MutableList<Pair<Int, String>>>()
        var maxCols = 0

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        var inRow = false
        var inCell = false
        var inValue = false
        var inInlineT = false
        var cellType = ""
        var cellColIndex = 0
        var lastColIndex = -1
        val cellText = StringBuilder()
        var currentRow = mutableListOf<Pair<Int, String>>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val name = parser.name.orEmpty().substringAfterLast(':')
            when (event) {
                XmlPullParser.START_TAG -> when (name) {
                    "row" -> {
                        inRow = true
                        currentRow = mutableListOf()
                        lastColIndex = -1
                    }
                    "c" -> if (inRow) {
                        inCell = true
                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                        val ref = parser.getAttributeValue(null, "r").orEmpty()
                        cellColIndex = columnRefToIndex(ref).takeIf { it >= 0 } ?: (lastColIndex + 1)
                        lastColIndex = cellColIndex
                        cellText.clear()
                    }
                    "v" -> if (inCell) inValue = true
                    "t" -> if (inCell && cellType == "inlineStr") inInlineT = true
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineT) cellText.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> when (name) {
                    "v" -> inValue = false
                    "t" -> inInlineT = false
                    "c" -> if (inRow) {
                        val raw = cellText.toString()
                        val value = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> raw
                        }.trim()
                        if (cellColIndex + 1 > maxCols) maxCols = cellColIndex + 1
                        currentRow.add(cellColIndex to value)
                        inCell = false
                    }
                    "row" -> {
                        if (currentRow.any { it.second.isNotEmpty() }) {
                            rawRows.add(currentRow)
                        }
                        inRow = false
                    }
                }
            }
            event = parser.next()
        }

        val boundedCols = maxCols.coerceAtMost(40)
        return rawRows.map { sparseRow ->
            val arr = Array(boundedCols) { "" }
            sparseRow.forEach { (col, value) ->
                if (col in 0 until boundedCols) arr[col] = value
            }
            arr.toList()
        }
    }

    private fun columnRefToIndex(cellRef: String): Int {
        var col = 0
        var hasLetters = false
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
                hasLetters = true
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
                hasLetters = true
            } else {
                break
            }
        }
        return if (hasLetters) col - 1 else -1
    }

    // ─────────────────────────────── PPTX ───────────────────────────────

    private fun parsePptx(file: File, title: String): ParsedDocument {
        val slides = mutableListOf<PowerPointSlideData>()
        val plain = StringBuilder()

        ZipFile(file).use { zip ->
            val notesByNumber = zip.entries().asSequence()
                .filter { it.name.startsWith("ppt/notesSlides/notesSlide") && it.name.endsWith(".xml") }
                .associate { entry ->
                    val num = entry.name.substringAfter("notesSlide").substringBefore(".xml").toIntOrNull() ?: 0
                    val text = zip.getInputStream(entry).use { extractAllATags(it) }.joinToString("\n").trim()
                    num to text
                }

            val slideEntries = zip.entries().asSequence()
                .filter { it.name.startsWith("ppt/slides/slide") && it.name.endsWith(".xml") }
                .sortedBy { entry ->
                    entry.name.substringAfter("slide").substringBefore(".xml").toIntOrNull() ?: 999
                }
                .toList()

            slideEntries.forEachIndexed { idx, entry ->
                val slideNum = entry.name.substringAfter("slide").substringBefore(".xml").toIntOrNull() ?: (idx + 1)
                val (paragraphs, tableRows) = zip.getInputStream(entry).use { parseSlideXml(it) }
                val slideTitle = paragraphs.firstOrNull().orEmpty().ifBlank { "Slide ${idx + 1}" }
                val body = if (paragraphs.size > 1) paragraphs.drop(1) else emptyList()
                val notes = notesByNumber[slideNum].orEmpty()
                val slideImages = readSlideImages(zip, slideNum)

                slides.add(
                    PowerPointSlideData(
                        index = idx + 1,
                        title = slideTitle,
                        bodyLines = body,
                        tableRows = tableRows,
                        speakerNotes = notes,
                        imageBytesList = slideImages
                    )
                )

                plain.appendLine("# $slideTitle")
                body.forEach { plain.appendLine("• $it") }
                tableRows.forEach { row -> plain.appendLine(row.joinToString(" | ")) }
                if (notes.isNotBlank()) plain.appendLine("[$notes]")
                plain.appendLine()
            }
        }

        if (slides.isEmpty()) {
            slides.add(PowerPointSlideData(index = 1, title = title, bodyLines = emptyList()))
        }

        return ParsedDocument(
            title = title,
            format = AttachmentType.POWERPOINT,
            plainText = plain.toString().trim(),
            payload = DocumentPayload.PowerPoint(slides)
        )
    }

    private fun readSlideImages(zip: ZipFile, slideNum: Int): List<ByteArray> {
        val relsEntry = zip.getEntry("ppt/slides/_rels/slide$slideNum.xml.rels") ?: return emptyList()
        val targetPaths = mutableListOf<String>()
        runCatching {
            zip.getInputStream(relsEntry).use { stream ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(stream, "UTF-8")
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG &&
                        parser.name.orEmpty().substringAfterLast(':') == "Relationship"
                    ) {
                        val relType = parser.getAttributeValue(null, "Type").orEmpty()
                        val target = parser.getAttributeValue(null, "Target").orEmpty()
                        if (relType.endsWith("/image") && target.isNotBlank()) {
                            val normalized = when {
                                target.startsWith("../") -> "ppt/${target.removePrefix("../")}"
                                target.startsWith("/") -> target.removePrefix("/")
                                target.startsWith("ppt/") -> target
                                else -> "ppt/slides/$target"
                            }
                            val ext = normalized.substringAfterLast('.').lowercase()
                            if (ext in setOf("png", "jpg", "jpeg", "webp")) {
                                targetPaths.add(normalized)
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
        val result = mutableListOf<ByteArray>()
        for (path in targetPaths.distinct().take(3)) {
            val mediaEntry = zip.getEntry(path) ?: continue
            if (mediaEntry.size in 1..4_500_000L) {
                runCatching {
                    zip.getInputStream(mediaEntry).use { it.readBytes() }
                }.getOrNull()?.let { result.add(it) }
            }
        }
        return result
    }

    private fun parseSlideXml(stream: InputStream): Pair<List<String>, List<List<String>>> {
        val paragraphs = mutableListOf<String>()
        val tableRows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        var inTable = false
        var inRow = false
        var inCell = false
        var inP = false
        var inT = false
        val pText = StringBuilder()
        val cellText = StringBuilder()
        var currentRow = mutableListOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val name = parser.name.orEmpty().substringAfterLast(':')
            when (event) {
                XmlPullParser.START_TAG -> when (name) {
                    "tbl" -> inTable = true
                    "tr" -> if (inTable) {
                        inRow = true
                        currentRow = mutableListOf()
                    }
                    "tc" -> if (inRow) {
                        inCell = true
                        cellText.clear()
                    }
                    "p" -> {
                        inP = true
                        pText.clear()
                    }
                    "t" -> if (inP) inT = true
                }
                XmlPullParser.TEXT -> {
                    if (inT) {
                        val txt = parser.text.orEmpty()
                        if (inCell) cellText.append(txt) else pText.append(txt)
                    }
                }
                XmlPullParser.END_TAG -> when (name) {
                    "t" -> inT = false
                    "p" -> {
                        if (inCell) {
                            if (cellText.isNotEmpty() && !cellText.endsWith(" ")) cellText.append(' ')
                        } else {
                            val t = pText.toString().trim()
                            if (t.isNotEmpty()) paragraphs.add(t)
                        }
                        inP = false
                    }
                    "tc" -> if (inRow) {
                        currentRow.add(cellText.toString().trim())
                        inCell = false
                    }
                    "tr" -> if (inTable) {
                        if (currentRow.any { it.isNotEmpty() }) tableRows.add(currentRow)
                        inRow = false
                    }
                    "tbl" -> inTable = false
                }
            }
            event = parser.next()
        }
        return paragraphs to tableRows
    }

    private fun extractAllATags(stream: InputStream): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")
        var inT = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val name = parser.name.orEmpty().substringAfterLast(':')
            when (event) {
                XmlPullParser.START_TAG -> if (name == "t") inT = true
                XmlPullParser.TEXT -> if (inT) {
                    val txt = parser.text.orEmpty().trim()
                    if (txt.isNotEmpty()) list.add(txt)
                }
                XmlPullParser.END_TAG -> if (name == "t") inT = false
            }
            event = parser.next()
        }
        return list
    }

    // ─────────────────────────── CSV / TSV / RTF / TXT ───────────────────────────

    private fun parseDelimitedTable(file: File, title: String, delimiter: Char): ParsedDocument {
        val text = decodeTextBestEffort(file)
        val rows = text.lines()
            .filter { it.isNotBlank() }
            .map { parseDelimitedLine(it, delimiter) }
        return ParsedDocument(
            title = title,
            format = AttachmentType.EXCEL,
            plainText = rows.joinToString("\n") { it.joinToString(" | ") },
            payload = DocumentPayload.Excel(listOf(ExcelSheetData(name = title.ifBlank { "Sheet 1" }, rows = rows)))
        )
    }

    private fun parseDelimitedLine(line: String, delimiter: Char): List<String> {
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    cells.add(cur.toString().trim())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
            i++
        }
        cells.add(cur.toString().trim())
        return cells
    }

    private fun parseRtf(file: File, title: String): ParsedDocument {
        val raw = decodeTextBestEffort(file)
        val cleaned = raw
            .replace(Regex("\\\\par[d]?\\b"), "\n")
            .replace(Regex("\\\\line\\b"), "\n")
            .replace(Regex("\\\\tab\\b"), "\t")
            .replace(Regex("\\\\'[0-9a-fA-F]{2}")) { " " }
            .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), "")
            .replace("{", "")
            .replace("}", "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val elements = cleaned.map { WordElement.Paragraph(text = it) }
        return ParsedDocument(
            title = title,
            format = AttachmentType.WORD,
            plainText = cleaned.joinToString("\n"),
            payload = DocumentPayload.Word(elements)
        )
    }

    private fun parsePlainText(file: File, title: String): ParsedDocument {
        val text = decodeTextBestEffort(file)
        val elements = text.lines()
            .map { it.trimEnd() }
            .map { line ->
                when {
                    line.startsWith("# ") -> WordElement.Paragraph(line.removePrefix("# "), headingLevel = 1, isBold = true)
                    line.startsWith("## ") -> WordElement.Paragraph(line.removePrefix("## "), headingLevel = 2, isBold = true)
                    line.startsWith("• ") || line.startsWith("- ") -> WordElement.Paragraph(line.drop(2), isBullet = true)
                    else -> WordElement.Paragraph(line)
                }
            }
        return ParsedDocument(
            title = title,
            format = AttachmentType.TEXT,
            plainText = text.trim(),
            payload = DocumentPayload.Word(elements)
        )
    }

    // ─────────────────────────── LEGACY .DOC / .XLS / .PPT ───────────────────────────

    /**
     * Best-effort offline text recovery for legacy binary OLE2 Office files (.doc, .xls, .ppt).
     * Extracts readable UTF-16LE (supports Arabic + Latin) and ASCII runs cleanly.
     */
    private fun parseLegacyBinary(
        file: File,
        title: String,
        targetType: AttachmentType,
        ext: String
    ): ParsedDocument {
        val bytes = file.readBytes()
        val utf16Runs = extractUtf16LeStrings(bytes)
        val asciiRuns = extractAsciiStrings(bytes)
        val merged = (utf16Runs + asciiRuns)
            .map { it.trim() }
            .filter { it.length >= 4 && !looksLikeBinaryNoise(it) }
            .distinct()
            .take(500)

        val plain = merged.joinToString("\n")
        val payload = when (targetType) {
            AttachmentType.EXCEL -> {
                val rows = merged.map { line ->
                    if (line.contains('\t')) line.split('\t')
                    else if (line.contains('|')) line.split('|').map { it.trim() }
                    else listOf(line)
                }
                DocumentPayload.Excel(listOf(ExcelSheetData(name = "Sheet 1", rows = rows)))
            }
            AttachmentType.POWERPOINT -> {
                val chunkSize = 6
                val slides = merged.chunked(chunkSize).ifEmpty { listOf(emptyList()) }
                    .mapIndexed { idx, chunk ->
                        PowerPointSlideData(
                            index = idx + 1,
                            title = chunk.firstOrNull() ?: "$title (${idx + 1})",
                            bodyLines = chunk.drop(1)
                        )
                    }
                DocumentPayload.PowerPoint(slides)
            }
            else -> DocumentPayload.Word(merged.map { WordElement.Paragraph(text = it) })
        }

        return ParsedDocument(
            title = title,
            format = targetType,
            plainText = plain,
            payload = payload,
            legacyExtensionWarning = ext
        )
    }

    private fun extractUtf16LeStrings(bytes: ByteArray): List<String> {
        val results = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            val code = (hi shl 8) or lo
            val ch = code.toChar()
            val readable = ch in ' '..'~' || ch in '\u0600'..'\u06FF' || ch == '\n' || ch == '\t'
            if (readable) {
                sb.append(ch)
            } else {
                if (sb.length >= 6) results.add(sb.toString())
                sb.clear()
            }
            i += 2
        }
        if (sb.length >= 6) results.add(sb.toString())
        return results
    }

    private fun extractAsciiStrings(bytes: ByteArray): List<String> {
        val results = mutableListOf<String>()
        val sb = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 32..126 || c == 9 || c == 10) {
                sb.append(c.toChar())
            } else {
                if (sb.length >= 8) results.add(sb.toString())
                sb.clear()
            }
        }
        if (sb.length >= 8) results.add(sb.toString())
        return results
    }

    private fun looksLikeBinaryNoise(s: String): Boolean {
        val lettersOrDigits = s.count { it.isLetterOrDigit() }
        if (lettersOrDigits < s.length * 0.45) return true
        val low = s.lowercase()
        return low.contains("root entry") ||
            low.contains("summaryinformation") ||
            low.contains("normal.dot") ||
            low.contains("microsoft word") ||
            low.contains("times new roman") ||
            low.contains("calibri") ||
            low.contains("xml version")
    }

    private fun decodeTextBestEffort(file: File): String {
        val bytes = file.readBytes()
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (utf8.contains('\uFFFD')) {
            runCatching { String(bytes, Charset.forName("windows-1256")) }.getOrDefault(utf8)
        } else {
            utf8
        }
    }
}
