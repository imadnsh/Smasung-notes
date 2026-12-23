package com.example.data.docs

import android.content.ContentValues
import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Offline cross-format converter generating genuine Microsoft Office OOXML files (.docx, .xlsx, .pptx)
 * and crisp Arabic/English PDFs via native Android PdfDocument + bundled Cairo font.
 * Saves a copy to Downloads (MediaStore zero-permission on API 29+) and returns a FileProvider URI
 * for immediate system sharing.
 */
object DocumentConverter {

    suspend fun convertAndSaveToDownloads(
        context: Context,
        title: String,
        targetFormat: TargetConvertFormat,
        plainText: String,
        parsedDocument: ParsedDocument? = null
    ): ConversionOutput = withContext(Dispatchers.IO) {
        val baseName = DocumentFormatResolver.sanitizeBaseFileName(title, "SamNotes_Document")
        val fileName = "${baseName}_${System.currentTimeMillis() % 100_000}.${targetFormat.extension}"

        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        // Clean stale cached exports (> 10 files)
        exportsDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach {
            runCatching { it.delete() }
        }
        val cacheFile = File(exportsDir, fileName)

        when (targetFormat) {
            TargetConvertFormat.WORD -> writeDocx(title, plainText, parsedDocument, cacheFile)
            TargetConvertFormat.EXCEL -> writeXlsx(title, plainText, parsedDocument, cacheFile)
            TargetConvertFormat.POWERPOINT -> writePptx(title, plainText, parsedDocument, cacheFile)
            TargetConvertFormat.PDF -> writePdf(context, title, plainText, parsedDocument, cacheFile)
        }

        val savedPath = copyIntoDownloads(context, cacheFile, fileName, targetFormat.mimeType)
        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            cacheFile
        )

        ConversionOutput(
            format = targetFormat,
            fileName = fileName,
            savedDisplayPath = savedPath,
            shareUri = shareUri,
            mimeType = targetFormat.mimeType
        )
    }

    private fun copyIntoDownloads(
        context: Context,
        source: File,
        fileName: String,
        mimeType: String
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SamNotesAI")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { inp -> inp.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return "Download/SamNotesAI/$fileName"
            }
        }

        // Legacy fallback (API 24-28)
        runCatching {
            @Suppress("DEPRECATION")
            val dlDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "SamNotesAI"
            ).apply { mkdirs() }
            val dst = File(dlDir, fileName)
            source.copyTo(dst, overwrite = true)
            return dst.absolutePath
        }
        return source.absolutePath
    }

    // ─────────────────────────────── DOCX WRITER ───────────────────────────────

    private fun writeDocx(
        title: String,
        plainText: String,
        parsed: ParsedDocument?,
        outFile: File
    ) {
        val elements = buildWordElements(title, plainText, parsed)
        val isRtl = DocumentFormatResolver.containsArabic(title + plainText)

        val bodyXml = StringBuilder()
        elements.forEach { el ->
            when (el) {
                is WordElement.Paragraph -> {
                    val pPr = StringBuilder()
                    if (isRtl) pPr.append("<w:bidi/>")
                    when {
                        el.headingLevel == 1 -> pPr.append("<w:pStyle w:val=\"Heading1\"/>")
                        el.headingLevel == 2 -> pPr.append("<w:pStyle w:val=\"Heading2\"/>")
                        el.isBullet -> pPr.append("<w:ind w:left=\"420\" w:hanging=\"220\"/>")
                    }
                    val rPr = StringBuilder()
                    if (isRtl) rPr.append("<w:rtl/>")
                    if (el.isBold || el.headingLevel > 0) rPr.append("<w:b/>")
                    if (el.isItalic) rPr.append("<w:i/>")
                    val sz = when (el.headingLevel) {
                        1 -> 34
                        2 -> 28
                        else -> 22
                    }
                    rPr.append("<w:sz w:val=\"$sz\"/><w:szCs w:val=\"$sz\"/>")
                    val prefix = if (el.isBullet) "• " else ""
                    bodyXml.append("<w:p><w:pPr>$pPr</w:pPr><w:r><w:rPr>$rPr</w:rPr>")
                    bodyXml.append("<w:t xml:space=\"preserve\">${escapeXml(prefix + el.text)}</w:t></w:r></w:p>")
                }
                is WordElement.Table -> {
                    bodyXml.append("<w:tbl><w:tblPr>")
                    if (isRtl) bodyXml.append("<w:bidiVisual/>")
                    bodyXml.append("<w:tblBorders>")
                    listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { edge ->
                        bodyXml.append("<w:$edge w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"B8B8C2\"/>")
                    }
                    bodyXml.append("</w:tblBorders></w:tblPr>")
                    el.rows.forEachIndexed { rIdx, row ->
                        bodyXml.append("<w:tr>")
                        row.forEach { cell ->
                            bodyXml.append("<w:tc><w:p><w:pPr>")
                            if (isRtl) bodyXml.append("<w:bidi/>")
                            bodyXml.append("</w:pPr><w:r><w:rPr>")
                            if (isRtl) bodyXml.append("<w:rtl/>")
                            if (rIdx == 0) bodyXml.append("<w:b/>")
                            bodyXml.append("<w:sz w:val=\"20\"/><w:szCs w:val=\"20\"/></w:rPr>")
                            bodyXml.append("<w:t xml:space=\"preserve\">${escapeXml(cell)}</w:t></w:r></w:p></w:tc>")
                        }
                        bodyXml.append("</w:tr>")
                    }
                    bodyXml.append("</w:tbl><w:p/>")
                }
            }
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $bodyXml
    <w:sectPr>
      <w:pgSz w:w="11906" w:h="16838"/>
      <w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/>
    </w:sectPr>
  </w:body>
</w:document>"""

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val docRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:rPr><w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/><w:basedOn w:val="Normal"/>
    <w:rPr><w:b/><w:color w:val="1A1A1E"/><w:sz w:val="34"/><w:szCs w:val="34"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/><w:basedOn w:val="Normal"/>
    <w:rPr><w:b/><w:color w:val="33333B"/><w:sz w:val="28"/><w:szCs w:val="28"/></w:rPr>
  </w:style>
</w:styles>"""

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            zip.writeEntry("[Content_Types].xml", contentTypes)
            zip.writeEntry("_rels/.rels", rootRels)
            zip.writeEntry("word/_rels/document.xml.rels", docRels)
            zip.writeEntry("word/styles.xml", stylesXml)
            zip.writeEntry("word/document.xml", documentXml)
        }
    }

    // ─────────────────────────────── XLSX WRITER ───────────────────────────────

    private fun writeXlsx(
        title: String,
        plainText: String,
        parsed: ParsedDocument?,
        outFile: File
    ) {
        val sheets = buildExcelSheets(title, plainText, parsed)
        val isRtl = DocumentFormatResolver.containsArabic(title + plainText)

        val sharedStrings = mutableListOf<String>()
        val stringMap = mutableMapOf<String, Int>()
        fun intern(s: String): Int = stringMap.getOrPut(s) {
            val idx = sharedStrings.size
            sharedStrings.add(s)
            idx
        }

        val sheetXmls = sheets.map { sheet ->
            val rowsXml = StringBuilder()
            sheet.rows.forEachIndexed { rIdx, row ->
                rowsXml.append("<row r=\"${rIdx + 1}\">")
                row.forEachIndexed { cIdx, cellVal ->
                    val ref = "${indexToColumnRef(cIdx)}${rIdx + 1}"
                    val numeric = cellVal.trim().replace(",", "").toDoubleOrNull()
                    if (numeric != null && cellVal.isNotBlank() && !cellVal.startsWith("0")) {
                        rowsXml.append("<c r=\"$ref\"><v>${cellVal.trim().replace(",", "")}</v></c>")
                    } else {
                        val sIdx = intern(cellVal)
                        rowsXml.append("<c r=\"$ref\" t=\"s\"><v>$sIdx</v></c>")
                    }
                }
                rowsXml.append("</row>")
            }
            val rtlAttr = if (isRtl) " rightToLeft=\"1\"" else ""
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetViews><sheetView workbookViewId="0"$rtlAttr/></sheetViews>
  <sheetData>$rowsXml</sheetData>
</worksheet>"""
        }

        val sharedXml = StringBuilder(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${sharedStrings.size}" uniqueCount="${sharedStrings.size}">"""
        )
        sharedStrings.forEach { s ->
            sharedXml.append("<si><t xml:space=\"preserve\">${escapeXml(s)}</t></si>")
        }
        sharedXml.append("</sst>")

        val workbookSheetsXml = sheets.mapIndexed { idx, s ->
            val safeName = escapeXml(s.name.replace(Regex("[\\\\/?*\\[\\]:]"), "_").take(31).ifBlank { "Sheet ${idx + 1}" })
            "<sheet name=\"$safeName\" sheetId=\"${idx + 1}\" r:id=\"rId${idx + 1}\"/>"
        }.joinToString("")

        val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>$workbookSheetsXml</sheets>
</workbook>"""

        val wbRels = StringBuilder(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">"""
        )
        sheets.indices.forEach { idx ->
            wbRels.append("<Relationship Id=\"rId${idx + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${idx + 1}.xml\"/>")
        }
        wbRels.append("<Relationship Id=\"rId${sheets.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings\" Target=\"sharedStrings.xml\"/>")
        wbRels.append("</Relationships>")

        val ctOverrides = sheets.indices.joinToString("") { idx ->
            "<Override PartName=\"/xl/worksheets/sheet${idx + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
        }
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
  $ctOverrides
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            zip.writeEntry("[Content_Types].xml", contentTypes)
            zip.writeEntry("_rels/.rels", rootRels)
            zip.writeEntry("xl/workbook.xml", workbookXml)
            zip.writeEntry("xl/_rels/workbook.xml.rels", wbRels.toString())
            zip.writeEntry("xl/sharedStrings.xml", sharedXml.toString())
            sheetXmls.forEachIndexed { idx, xml ->
                zip.writeEntry("xl/worksheets/sheet${idx + 1}.xml", xml)
            }
        }
    }

    // ─────────────────────────────── PPTX WRITER ───────────────────────────────

    private fun writePptx(
        title: String,
        plainText: String,
        parsed: ParsedDocument?,
        outFile: File
    ) {
        val slides = buildSlides(title, plainText, parsed)
        val isRtl = DocumentFormatResolver.containsArabic(title + plainText)

        val slideRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"/>"""

        val slideXmls = slides.map { slide ->
            val rtlAttr = if (isRtl) " rtl=\"1\" algn=\"r\"" else " algn=\"l\""
            val bodyParas = buildString {
                slide.bodyLines.take(12).forEach { line ->
                    append("<a:p><a:pPr$rtlAttr/><a:r><a:rPr lang=\"ar-SA\" sz=\"2000\"><a:solidFill><a:srgbClr val=\"E6E6EA\"/></a:solidFill></a:rPr>")
                    append("<a:t>• ${escapeXml(line)}</a:t></a:r></a:p>")
                }
                slide.tableRows.take(8).forEach { row ->
                    append("<a:p><a:pPr$rtlAttr/><a:r><a:rPr lang=\"ar-SA\" sz=\"1600\"><a:solidFill><a:srgbClr val=\"C8C8D2\"/></a:solidFill></a:rPr>")
                    append("<a:t>${escapeXml(row.joinToString("  |  "))}</a:t></a:r></a:p>")
                }
                if (slide.bodyLines.isEmpty() && slide.tableRows.isEmpty()) {
                    append("<a:p><a:pPr$rtlAttr/><a:r><a:rPr sz=\"1800\"><a:solidFill><a:srgbClr val=\"A0A0AA\"/></a:solidFill></a:rPr><a:t> </a:t></a:r></a:p>")
                }
            }

            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld>
    <p:bg><p:bgPr><a:solidFill><a:srgbClr val="141418"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
      <p:sp>
        <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
        <p:spPr><a:xfrm><a:off x="685800" y="457200"/><a:ext cx="10820400" cy="1143000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
        <p:txBody><a:bodyPr/><a:lstStyle/>
          <a:p><a:pPr$rtlAttr/><a:r><a:rPr lang="ar-SA" sz="3200" b="1"><a:solidFill><a:srgbClr val="FF6B6B"/></a:solidFill></a:rPr><a:t>${escapeXml(slide.title)}</a:t></a:r></a:p>
        </p:txBody>
      </p:sp>
      <p:sp>
        <p:nvSpPr><p:cNvPr id="3" name="Content"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
        <p:spPr><a:xfrm><a:off x="685800" y="1752600"/><a:ext cx="10820400" cy="4572000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
        <p:txBody><a:bodyPr wrap="square"/><a:lstStyle/>$bodyParas</p:txBody>
      </p:sp>
    </p:spTree>
  </p:cSld>
</p:sld>"""
        }

        val sldIdLst = slides.indices.joinToString("") { idx ->
            "<p:sldId id=\"${256 + idx}\" r:id=\"rId${idx + 1}\"/>"
        }
        val presentationXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:sldIdLst>$sldIdLst</p:sldIdLst>
  <p:sldSz cx="12192000" cy="6858000"/>
  <p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""

        val presRels = StringBuilder(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">"""
        )
        slides.indices.forEach { idx ->
            presRels.append("<Relationship Id=\"rId${idx + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide${idx + 1}.xml\"/>")
        }
        presRels.append("</Relationships>")

        val ctOverrides = slides.indices.joinToString("") { idx ->
            "<Override PartName=\"/ppt/slides/slide${idx + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
        }
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  $ctOverrides
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            zip.writeEntry("[Content_Types].xml", contentTypes)
            zip.writeEntry("_rels/.rels", rootRels)
            zip.writeEntry("ppt/presentation.xml", presentationXml)
            zip.writeEntry("ppt/_rels/presentation.xml.rels", presRels.toString())
            slideXmls.forEachIndexed { idx, xml ->
                zip.writeEntry("ppt/slides/slide${idx + 1}.xml", xml)
                zip.writeEntry("ppt/slides/_rels/slide${idx + 1}.xml.rels", slideRels)
            }
        }
    }

    // ─────────────────────────────── PDF WRITER ───────────────────────────────

    private fun writePdf(
        context: Context,
        title: String,
        plainText: String,
        parsed: ParsedDocument?,
        outFile: File
    ) {
        val pageW = 595
        val pageH = 842
        val margin = 44f
        val contentW = (pageW - margin * 2).toInt()

        val cairoTypeface = runCatching {
            ResourcesCompat.getFont(context, R.font.cairo)
        }.getOrNull() ?: Typeface.DEFAULT

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#111115")
            textSize = 18f
            typeface = Typeface.create(cairoTypeface, Typeface.BOLD)
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#C93B3B")
            textSize = 13.5f
            typeface = Typeface.create(cairoTypeface, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#222228")
            textSize = 11f
            typeface = cairoTypeface
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#888894")
            textSize = 9f
            typeface = cairoTypeface
        }
        val rulePaint = Paint().apply {
            color = AndroidColor.parseColor("#E0E0E6")
            strokeWidth = 1f
        }

        val elements = buildWordElements(title, plainText, parsed)
        val doc = PdfDocument()
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = page.canvas
        var y = margin

        fun finishAndStartPage() {
            canvas.drawText("SamNotes AI  ·  $pageNum", margin, pageH - 22f, footerPaint)
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            canvas = page.canvas
            y = margin
        }

        fun drawWrapped(text: String, paint: TextPaint, extraGap: Float) {
            if (text.isBlank()) {
                y += 8f
                return
            }
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, contentW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1.15f)
                .build()
            if (y + layout.height > pageH - 48f && y > margin + 20f) {
                finishAndStartPage()
            }
            canvas.save()
            canvas.translate(margin, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + extraGap
        }

        elements.forEach { el ->
            when (el) {
                is WordElement.Paragraph -> when {
                    el.headingLevel == 1 -> {
                        drawWrapped(el.text, titlePaint, 8f)
                        canvas.drawLine(margin, y - 3f, pageW - margin, y - 3f, rulePaint)
                        y += 8f
                    }
                    el.headingLevel >= 2 -> drawWrapped(el.text, headingPaint, 6f)
                    el.isBullet -> drawWrapped("• ${el.text}", bodyPaint, 5f)
                    else -> drawWrapped(el.text, bodyPaint, 6f)
                }
                is WordElement.Table -> {
                    el.rows.forEach { row ->
                        drawWrapped(row.joinToString("  |  "), bodyPaint, 4f)
                    }
                    y += 8f
                }
            }
        }

        canvas.drawText("SamNotes AI  ·  $pageNum", margin, pageH - 22f, footerPaint)
        doc.finishPage(page)

        FileOutputStream(outFile).use { out ->
            doc.writeTo(out)
        }
        doc.close()
    }

    // ─────────────────────────────── CONTENT MAPPERS ───────────────────────────────

    private fun buildWordElements(
        title: String,
        plainText: String,
        parsed: ParsedDocument?
    ): List<WordElement> {
        val out = mutableListOf<WordElement>()
        if (title.isNotBlank()) out.add(WordElement.Paragraph(title, headingLevel = 1, isBold = true))
        when (val p = parsed?.payload) {
            is DocumentPayload.Word -> out.addAll(p.elements)
            is DocumentPayload.Excel -> p.sheets.forEach { sheet ->
                out.add(WordElement.Paragraph(sheet.name, headingLevel = 2, isBold = true))
                if (sheet.rows.isNotEmpty()) out.add(WordElement.Table(sheet.rows.take(150)))
            }
            is DocumentPayload.PowerPoint -> p.slides.forEach { slide ->
                out.add(WordElement.Paragraph(slide.title, headingLevel = 2, isBold = true))
                slide.bodyLines.forEach { out.add(WordElement.Paragraph(it, isBullet = true)) }
                if (slide.tableRows.isNotEmpty()) out.add(WordElement.Table(slide.tableRows))
                if (slide.speakerNotes.isNotBlank()) {
                    out.add(WordElement.Paragraph(slide.speakerNotes, isItalic = true))
                }
            }
            null -> plainText.lines().forEach { line ->
                val t = line.trim()
                when {
                    t.startsWith("# ") -> out.add(WordElement.Paragraph(t.removePrefix("# "), headingLevel = 2, isBold = true))
                    t.startsWith("• ") || t.startsWith("- ") -> out.add(WordElement.Paragraph(t.drop(2), isBullet = true))
                    t.isNotEmpty() -> out.add(WordElement.Paragraph(t))
                }
            }
        }
        return out.ifEmpty { listOf(WordElement.Paragraph(plainText.ifBlank { title })) }
    }

    private fun buildExcelSheets(
        title: String,
        plainText: String,
        parsed: ParsedDocument?
    ): List<ExcelSheetData> {
        return when (val p = parsed?.payload) {
            is DocumentPayload.Excel -> p.sheets
            is DocumentPayload.PowerPoint -> listOf(
                ExcelSheetData(
                    name = "Slides",
                    rows = listOf(listOf("Slide", "Title", "Content")) + p.slides.map { s ->
                        listOf(s.index.toString(), s.title, s.bodyLines.joinToString(" • "))
                    }
                )
            )
            is DocumentPayload.Word -> {
                val rows = mutableListOf<List<String>>()
                rows.add(listOf("Type", "Content"))
                p.elements.forEach { el ->
                    when (el) {
                        is WordElement.Paragraph -> if (el.text.isNotBlank()) {
                            rows.add(listOf(if (el.headingLevel > 0) "Heading" else "Text", el.text))
                        }
                        is WordElement.Table -> rows.addAll(el.rows)
                    }
                }
                listOf(ExcelSheetData(name = title.take(28).ifBlank { "Data" }, rows = rows))
            }
            null -> {
                val lines = plainText.lines().filter { it.isNotBlank() }
                val rows = mutableListOf<List<String>>()
                if (lines.any { it.contains('|') }) {
                    lines.forEach { line ->
                        if (line.contains('|')) {
                            rows.add(line.trim().trim('|').split('|').map { it.trim() })
                        } else {
                            rows.add(listOf(line.trim()))
                        }
                    }
                } else {
                    rows.add(listOf("#", "Content"))
                    lines.forEachIndexed { idx, line ->
                        rows.add(listOf((idx + 1).toString(), line.trim()))
                    }
                }
                listOf(ExcelSheetData(name = title.take(28).ifBlank { "Sheet 1" }, rows = rows))
            }
        }
    }

    private fun buildSlides(
        title: String,
        plainText: String,
        parsed: ParsedDocument?
    ): List<PowerPointSlideData> {
        return when (val p = parsed?.payload) {
            is DocumentPayload.PowerPoint -> p.slides
            is DocumentPayload.Excel -> p.sheets.mapIndexed { idx, s ->
                PowerPointSlideData(
                    index = idx + 1,
                    title = s.name,
                    bodyLines = emptyList(),
                    tableRows = s.rows.take(10)
                )
            }
            is DocumentPayload.Word -> {
                val slides = mutableListOf<PowerPointSlideData>()
                var curTitle = title.ifBlank { "Slide 1" }
                var curBullets = mutableListOf<String>()
                var curTable = mutableListOf<List<String>>()
                fun flush() {
                    if (curBullets.isNotEmpty() || curTable.isNotEmpty() || slides.isEmpty()) {
                        slides.add(PowerPointSlideData(slides.size + 1, curTitle, curBullets.toList(), curTable.toList()))
                        curBullets = mutableListOf()
                        curTable = mutableListOf()
                    }
                }
                p.elements.forEach { el ->
                    when (el) {
                        is WordElement.Paragraph -> {
                            if (el.headingLevel > 0) {
                                flush()
                                curTitle = el.text
                            } else if (el.text.isNotBlank()) {
                                curBullets.add(el.text)
                                if (curBullets.size >= 7) flush()
                            }
                        }
                        is WordElement.Table -> curTable.addAll(el.rows)
                    }
                }
                flush()
                slides
            }
            null -> {
                val lines = plainText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (lines.isEmpty()) {
                    listOf(PowerPointSlideData(1, title.ifBlank { "SamNotes AI" }, emptyList()))
                } else {
                    val slides = mutableListOf<PowerPointSlideData>()
                    var curTitle = title.ifBlank { "Overview" }
                    var curBullets = mutableListOf<String>()
                    lines.forEach { line ->
                        if (line.startsWith("# ")) {
                            if (curBullets.isNotEmpty()) {
                                slides.add(PowerPointSlideData(slides.size + 1, curTitle, curBullets.toList()))
                                curBullets = mutableListOf()
                            }
                            curTitle = line.removePrefix("# ").trim()
                        } else {
                            curBullets.add(line.removePrefix("• ").removePrefix("- ").trim())
                            if (curBullets.size >= 6) {
                                slides.add(PowerPointSlideData(slides.size + 1, curTitle, curBullets.toList()))
                                curBullets = mutableListOf()
                            }
                        }
                    }
                    if (curBullets.isNotEmpty() || slides.isEmpty()) {
                        slides.add(PowerPointSlideData(slides.size + 1, curTitle, curBullets.toList()))
                    }
                    slides
                }
            }
        }
    }

    private fun indexToColumnRef(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A' + rem))
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun escapeXml(s: String): String = buildString(s.length) {
        for (ch in s) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\n' || ch == '\r' || ch == '\t') append(ch)
            }
        }
    }

    private fun ZipOutputStream.writeEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }
}
