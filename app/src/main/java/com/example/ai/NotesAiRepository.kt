package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private const val TAG = "NotesAiRepo"
private const val FAST_MODEL_NAME = "gemini-3.5-flash-lite"
private const val ACCURATE_MODEL_NAME = "gemini-4-hydrogen"
private const val FAST_TIMEOUT_MS = 25_000L
private const val ACCURATE_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class NotesAiRepository {

    private val ocrSchema = Schema.obj(
        properties = mapOf(
            "original_ocr" to Schema.string(
                description = "Complete reconstructed RTL Arabic or LTR English text from the image/slide/table, preserving natural reading order and paragraph breaks without inventing facts."
            ),
            "summary" to Schema.string(
                description = "Intelligent, substantive summary in the source language: an opening core-idea sentence followed by meaningful bullets (•) explaining key ideas, definitions, steps, comparisons, and numbers — NEVER just bare headings or titles."
            ),
            "confidence" to Schema.enumeration(
                values = listOf("high", "medium", "low"),
                description = "Visual OCR legibility confidence."
            )
        )
    )

    private fun createOcrModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = ocrSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are SamNotes AI, an expert bilingual (Arabic RTL & English LTR) document reader and summarizer modeled after Samsung Notes Galaxy AI. " +
                        "Read all text carefully from the visual page/slides/tables (and mentally fix any reversed or scrambled Arabic order if a raw PDF text hint is supplied). " +
                        "For `original_ocr`, faithfully reconstruct the text in proper reading order. " +
                        "For `summary`, NEVER merely list headings or titles! Synthesize a smart, well-connected, truly useful summary in the same language: " +
                        "start with 1–2 sentences capturing the core idea, then write informative • bullets explaining the actual arguments, definitions, stages, causes/effects, and numbers/KPIs."
                )
            }
        )

    private fun createTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "SamNotes AI: concise bilingual (Arabic RTL / English LTR) note assistant. " +
                        "Keep the source language unless translating. " +
                        "Use # headings, • bullets, and [ ] checkboxes. No filler."
                )
            }
        )

    private val fastOcrModel by lazy {
        createOcrModel(FAST_MODEL_NAME, ThinkingLevel.MINIMAL)
    }

    private val accurateOcrModel by lazy {
        createOcrModel(ACCURATE_MODEL_NAME, ThinkingLevel.LOW)
    }

    private val fastTextModel by lazy {
        createTextModel(FAST_MODEL_NAME, ThinkingLevel.MINIMAL)
    }

    private val accurateTextModel by lazy {
        createTextModel(ACCURATE_MODEL_NAME, ThinkingLevel.LOW)
    }

    /** Pre-warms lazy Firebase AI model instances to eliminate first-tap initialization lag. */
    fun warmUp() {
        runCatching {
            fastTextModel
            fastOcrModel
        }
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        preferFast: Boolean,
        fastModel: GenerativeModel,
        accurateModel: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        val (first, firstName, firstTimeout) = if (preferFast) {
            Triple(fastModel, FAST_MODEL_NAME, FAST_TIMEOUT_MS)
        } else {
            Triple(accurateModel, ACCURATE_MODEL_NAME, ACCURATE_TIMEOUT_MS)
        }
        val (second, secondName, secondTimeout) = if (preferFast) {
            Triple(accurateModel, ACCURATE_MODEL_NAME, ACCURATE_TIMEOUT_MS)
        } else {
            Triple(fastModel, FAST_MODEL_NAME, FAST_TIMEOUT_MS)
        }

        try {
            return withTimeout(firstTimeout) { block(first, firstName) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "$firstName timed out; failing over to $secondName", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                Log.e(TAG, "$firstName non-transient failure", e)
                throw e
            }
            Log.w(TAG, "$firstName transient error; failing over to $secondName", e)
        }
        return try {
            withTimeout(secondTimeout) { block(second, secondName) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$secondName fallback failure", e)
            throw e
        }
    }

    /** Lightweight connectivity and App Check verification probe for Settings diagnostics. */
    suspend fun pingConnection(preferFast: Boolean = true): String {
        val (_, modelName) = runWithFallback(
            preferFast = preferFast,
            fastModel = fastTextModel,
            accurateModel = accurateTextModel
        ) { model, name ->
            val resp = model.generateContent("Reply with OK.")
            resp.text.orEmpty() to name
        }
        return modelName
    }

    /** Compresses single or multi-page vertical OCR strips to sharp JPEG for fast upload. */
    private suspend fun encodeFastOcrJpeg(bitmap: Bitmap): ByteArray = withContext(Dispatchers.Default) {
        val maxW = 1150f
        val maxH = 2800f
        val scaleW = if (bitmap.width > maxW) maxW / bitmap.width else 1f
        val scaleH = if (bitmap.height > maxH) maxH / bitmap.height else 1f
        val ratio = minOf(scaleW, scaleH)
        val scaled = if (ratio < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            if (scaled !== bitmap) scaled.recycle()
            out.toByteArray()
        }
    }

    suspend fun runVisionOcr(
        croppedBitmap: Bitmap,
        optionalRawHint: String? = null,
        preferFast: Boolean = true
    ): AiSheetResult {
        val startMs = System.currentTimeMillis()
        val imageBytes = encodeFastOcrJpeg(croppedBitmap)

        val prompt = content {
            inlineData(imageBytes, "image/jpeg")
            text(
                buildString {
                    append(
                        "1) In `original_ocr`: reconstruct ALL visible text cleanly in correct RTL Arabic / LTR English reading order (multi-column cards, slides, diagrams, tables, and bullets). " +
                            "2) In `summary`: write a SMART, substantive summary in the same language — NOT just headings! " +
                            "Open with 1–2 sentences explaining the overall message, then give 4–6 meaningful • bullets that explain each key concept, relationship, step, or figure clearly. " +
                            "3) Set `confidence` to high, medium, or low."
                    )
                    if (!optionalRawHint.isNullOrBlank()) {
                        append("\nOptional raw PDF text hint (may have reversed/broken Arabic letters; always trust the visual layout & reconstruct clean meaning): ")
                        append(optionalRawHint.take(600))
                    }
                }
            )
        }

        val (rawJson, modelName) = runWithFallback(
            preferFast = preferFast,
            fastModel = fastOcrModel,
            accurateModel = accurateOcrModel
        ) { model, name ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString().trim() to name
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Gemini returned an empty Vision OCR response.")
        }

        val cleanedJson = rawJson
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val obj = JSONObject(cleanedJson)
        val originalOcr = obj.optString("original_ocr", "").trim()
        val summary = obj.optString("summary", "").trim()
        val confidence = when (obj.optString("confidence", "medium").lowercase()) {
            "high" -> OcrConfidence.HIGH
            "low" -> OcrConfidence.LOW
            else -> OcrConfidence.MEDIUM
        }

        return AiSheetResult(
            action = AiActionType.VISION_OCR,
            sourceKind = AiSourceKind.VISION_OCR,
            originalText = originalOcr,
            summaryText = summary.ifBlank { originalOcr },
            confidence = confidence,
            modelUsed = modelName,
            elapsedMs = System.currentTimeMillis() - startMs,
            lastCropBitmap = croppedBitmap,
            lastHintText = optionalRawHint
        )
    }

    suspend fun runTextAssistant(
        action: AiActionType,
        sourceText: String,
        summaryLength: SummaryLength = SummaryLength.STANDARD,
        studioMode: CreativeStudioMode = CreativeStudioMode.FLASHCARDS,
        preferFast: Boolean = true,
        onPartial: ((String) -> Unit)? = null
    ): AiSheetResult {
        val cleaned = sourceText.trim()
        if (cleaned.isEmpty()) {
            throw IllegalArgumentException("Please enter text first.")
        }
        val startMs = System.currentTimeMillis()

        val instruction = when (action) {
            AiActionType.AUTO_FORMAT ->
                "Restructure into clean # headings, • bullets, and [ ] checklist items. Keep all facts & language."
            AiActionType.SUMMARISE -> when (summaryLength) {
                SummaryLength.BRIEF ->
                    "Note: If any Arabic words/sentences appear reversed, disconnected, or scrambled from PDF copy-paste, mentally reconstruct the intended Arabic reading order FIRST — never output scrambled text.\n" +
                        "Write an EASY, ULTRA-BRIEF summary in the source language with minimal explanation:\n" +
                        "- Give 1 short, crystal-clear sentence capturing the main point.\n" +
                        "- Follow with 2–3 very short • bullets (max 1 line each) highlighting only the essentials."
                SummaryLength.STANDARD ->
                    "Note: If any Arabic words/sentences appear reversed, disconnected, or scrambled from PDF copy-paste, mentally reconstruct the intended Arabic reading order FIRST — never output scrambled text.\n" +
                        "Write a SMART, cohesive summary in the source language (NOT just a list of headings or titles!):\n" +
                        "- Start with 1–2 clear sentences capturing the main idea and context.\n" +
                        "- Follow with 4–6 substantive • bullets where each bullet actually explains a key point, definition, process stage, comparison, cause/effect, or metric."
                SummaryLength.DETAILED ->
                    "Note: If any Arabic words/sentences appear reversed, disconnected, or scrambled from PDF copy-paste, mentally reconstruct the intended Arabic reading order FIRST — never output scrambled text.\n" +
                        "Write a DEEP, well-organized study summary in the source language (NOT bare headings!):\n" +
                        "- Begin with a clear overview paragraph synthesizing the central thesis.\n" +
                        "- Group related concepts under concise # headings, with detailed • bullets explaining mechanisms, definitions, stages, comparisons, examples, and exact numbers/KPIs.\n" +
                        "- End with 2–3 practical key takeaways."
            }
            AiActionType.SPELLING ->
                "Fix spelling, grammar, and punctuation errors (AR/EN). Keep tone, facts, and language."
            AiActionType.TRANSLATE ->
                "Translate Arabic to natural English or English to modern standard Arabic. Keep headings and bullets."
            AiActionType.CREATIVE_STUDIO -> when (studioMode) {
                CreativeStudioMode.FLASHCARDS ->
                    "Create 5 concise flashcards:\nس: ... / ج: ... (Arabic) or Q: ... / A: ... (English)."
                CreativeStudioMode.QUIZ ->
                    "Create 4 short multiple-choice quiz questions with answers at the end, in the source language."
                CreativeStudioMode.TAKEAWAYS ->
                    "Extract 5 actionable key takeaways as • bullets in the source language."
            }
            AiActionType.VISION_OCR ->
                "Clean and summarize this text."
        }

        val fullPrompt = "$instruction\n\n$cleaned"

        val (output, modelName) = runWithFallback(
            preferFast = preferFast,
            fastModel = fastTextModel,
            accurateModel = accurateTextModel
        ) { model, name ->
            val buffer = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartial?.invoke(buffer.toString())
                }
            }
            buffer.toString().trim() to name
        }

        if (output.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        return AiSheetResult(
            action = action,
            sourceKind = AiSourceKind.TEXT_SELECTION,
            originalText = cleaned,
            summaryText = output,
            confidence = OcrConfidence.HIGH,
            modelUsed = modelName,
            elapsedMs = System.currentTimeMillis() - startMs
        )
    }
}
