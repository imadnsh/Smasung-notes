package com.example.data.docs

import android.content.Context
import android.util.Log
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "PdfTextExtractor"

/**
 * Extracts real embedded selectable text page-by-page using PDFBox-Android (offline).
 * Automatically leaves empty pages blank so the UI can prompt the user to switch to Vision OCR
 * on scanned/image-only PDFs.
 */
object PdfTextExtractor {

    @Volatile
    private var initialized = false

    private fun ensureInit(context: Context) {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    runCatching {
                        PDFBoxResourceLoader.init(context.applicationContext)
                        initialized = true
                    }.onFailure {
                        Log.w(TAG, "PDFBoxResourceLoader init warning", it)
                    }
                }
            }
        }
    }

    suspend fun extractAllPages(context: Context, pdfFile: File): List<String> =
        withContext(Dispatchers.IO) {
            ensureInit(context)
            if (!pdfFile.exists()) return@withContext emptyList()
            runCatching {
                PDDocument.load(pdfFile).use { doc ->
                    val count = doc.numberOfPages.coerceAtLeast(0)
                    val stripper = PDFTextStripper().apply {
                        sortByPosition = true
                    }
                    val pages = ArrayList<String>(count)
                    for (pageNum in 1..count) {
                        stripper.startPage = pageNum
                        stripper.endPage = pageNum
                        val raw = runCatching { stripper.getText(doc) }.getOrDefault("")
                        pages.add(cleanExtractedPageText(raw))
                    }
                    pages
                }
            }.getOrElse { e ->
                Log.e(TAG, "Failed extracting PDF text from ${pdfFile.name}", e)
                emptyList()
            }
        }

    suspend fun extractPageText(context: Context, pdfFile: File, pageIndexZeroBased: Int): String =
        withContext(Dispatchers.IO) {
            ensureInit(context)
            if (!pdfFile.exists()) return@withContext ""
            runCatching {
                PDDocument.load(pdfFile).use { doc ->
                    val pageNum = (pageIndexZeroBased + 1).coerceIn(1, doc.numberOfPages.coerceAtLeast(1))
                    val stripper = PDFTextStripper().apply {
                        sortByPosition = true
                        startPage = pageNum
                        endPage = pageNum
                    }
                    cleanExtractedPageText(stripper.getText(doc))
                }
            }.getOrDefault("")
        }

    private fun cleanExtractedPageText(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
