package com.example.ai

import android.graphics.Bitmap

enum class OcrConfidence {
    HIGH,
    MEDIUM,
    LOW
}

enum class AiSourceKind {
    VISION_OCR,
    TEXT_SELECTION
}

enum class AiActionType {
    AUTO_FORMAT,
    SUMMARISE,
    SPELLING,
    TRANSLATE,
    CREATIVE_STUDIO,
    VISION_OCR
}

enum class SummaryLength {
    BRIEF,
    STANDARD,
    DETAILED
}

enum class CreativeStudioMode {
    FLASHCARDS,
    QUIZ,
    TAKEAWAYS
}

data class AiSheetResult(
    val action: AiActionType,
    val sourceKind: AiSourceKind,
    val originalText: String,
    val summaryText: String,
    val confidence: OcrConfidence,
    val modelUsed: String = "",
    val elapsedMs: Long = 0L,
    val lastCropBitmap: Bitmap? = null,
    val lastHintText: String? = null
)

sealed interface AiSheetState {
    data object Menu : AiSheetState
    data class Loading(val elapsedSeconds: Int, val action: AiActionType) : AiSheetState
    data class Streaming(
        val partialText: String,
        val elapsedSeconds: Int,
        val action: AiActionType
    ) : AiSheetState
    data class Success(val result: AiSheetResult) : AiSheetState
    data class Error(
        val message: String,
        val lastCropBitmap: Bitmap? = null,
        val lastHintText: String? = null
    ) : AiSheetState
}
