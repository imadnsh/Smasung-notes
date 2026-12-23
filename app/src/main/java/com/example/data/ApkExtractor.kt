package com.example.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

sealed interface ApkExtractResult {
    data class Success(val displayPath: String) : ApkExtractResult
    data object NeedsDocumentPicker : ApkExtractResult
    data class Error(val message: String) : ApkExtractResult
}

object ApkExtractor {

    const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    fun buildExportFileName(): String {
        val cleanVersion = BuildConfig.VERSION_NAME.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "SamNotesAI_v${cleanVersion}.apk"
    }

    fun getInstalledApkFile(context: Context): File? {
        val path = context.applicationInfo.publicSourceDir ?: context.applicationInfo.sourceDir
        if (path.isNullOrBlank()) return null
        val file = File(path)
        return if (file.exists() && file.canRead()) file else null
    }

    suspend fun extractToDownloads(context: Context): ApkExtractResult = withContext(Dispatchers.IO) {
        val sourceApk = getInstalledApkFile(context)
            ?: return@withContext ApkExtractResult.Error("Installed APK source could not be located.")

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext ApkExtractResult.NeedsDocumentPicker
        }

        val fileName = buildExportFileName()
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, APK_MIME_TYPE)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        var insertedUri: Uri? = null
        try {
            insertedUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext ApkExtractResult.Error("Unable to create file in Downloads.")

            resolver.openOutputStream(insertedUri)?.use { output ->
                FileInputStream(sourceApk).use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
                output.flush()
            } ?: return@withContext ApkExtractResult.Error("Unable to open Downloads output stream.")

            val completedValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(insertedUri, completedValues, null, null)

            ApkExtractResult.Success("/sdcard/Download/$fileName")
        } catch (e: Exception) {
            insertedUri?.let {
                try {
                    resolver.delete(it, null, null)
                } catch (_: Exception) {
                }
            }
            ApkExtractResult.Error(e.localizedMessage ?: "Failed to extract APK.")
        }
    }

    suspend fun extractToUri(context: Context, destinationUri: Uri): ApkExtractResult =
        withContext(Dispatchers.IO) {
            val sourceApk = getInstalledApkFile(context)
                ?: return@withContext ApkExtractResult.Error("Installed APK source could not be located.")
            try {
                context.contentResolver.openOutputStream(destinationUri)?.use { output ->
                    FileInputStream(sourceApk).use { input ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                    output.flush()
                } ?: return@withContext ApkExtractResult.Error("Unable to write to selected destination.")
                ApkExtractResult.Success(destinationUri.lastPathSegment ?: buildExportFileName())
            } catch (e: Exception) {
                ApkExtractResult.Error(e.localizedMessage ?: "Failed to extract APK.")
            }
        }
}
