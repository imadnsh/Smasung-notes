package com.example.data

enum class AppThemeMode {
    DARK,
    LIGHT
}

enum class TextDirPreference {
    RTL,
    LTR
}

enum class AppLanguage {
    SYSTEM,
    ARABIC,
    ENGLISH
}

enum class NoteSortOrder {
    NEWEST,
    OLDEST,
    TITLE
}

enum class PdfReadingMode {
    DIRECT_TEXT,
    VISION_OCR
}

data class SamNotesPrefs(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val defaultDirection: TextDirPreference = TextDirPreference.RTL,
    val appLanguage: AppLanguage = AppLanguage.ARABIC,
    val isGridView: Boolean = true,
    val sortOrder: NoteSortOrder = NoteSortOrder.NEWEST,
    val aiFastMode: Boolean = true,
    val pdfReadingMode: PdfReadingMode = PdfReadingMode.VISION_OCR
)
