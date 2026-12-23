package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isDefault: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String,
    val folderId: String? = null,
    val title: String = "",
    val blocksJson: String = "[]",
    val plainTextIndex: String = "",
    val ocrTextIndex: String = "",
    val inkStrokesJson: String = "[]",
    val direction: String = "RTL",
    val fontSizeSp: Float = 16f,
    val isPinned: Boolean = false,
    val deletedAt: Long? = null,
    val hasPdf: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "attachments")
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val type: String, // IMAGE, PDF, AUDIO_PLACEHOLDER
    val localPath: String,
    val displayName: String,
    val pageCount: Int = 1,
    val createdAt: Long = System.currentTimeMillis()
)
