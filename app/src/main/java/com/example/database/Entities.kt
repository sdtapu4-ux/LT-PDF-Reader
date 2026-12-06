package com.example.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String = "#00E5FF",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "authorized_folders",
    indices = [Index(value = ["treeUriString"], unique = true)]
)
data class AuthorizedFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treeUriString: String,
    val displayName: String,
    val category: String = "CUSTOM", // DOWNLOADS, DOCUMENTS, CUSTOM
    val hasAccess: Boolean = true,
    val pdfCount: Int = 0,
    val lastScannedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "documents",
    indices = [
        Index(value = ["uriString"], unique = true),
        Index(value = ["folderId"]),
        Index(value = ["parentFolderUri"])
    ]
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uriString: String,
    val displayName: String,
    val folderId: Long? = null,
    val parentFolderUri: String? = null,
    val folderName: String = "Local Vault",
    val fileSizeBytes: Long = 0L,
    val modifiedAt: Long = System.currentTimeMillis(),
    val pageCount: Int = 0,
    val thumbnailPath: String? = null,
    val lastOpenedPage: Int = 0,
    val lastOpenedAt: Long = 0L,
    val isFavorite: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAt: Long? = null,
    val category: String = "PDF",
    val sourceType: String = "IMPORTED", // SAF, MEDIASTORE, VAULT, IMPORTED
    val isCorrupted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "recent_documents",
    indices = [Index(value = ["uriString"], unique = true)]
)
data class RecentDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long? = null,
    val uriString: String,
    val displayName: String,
    val lastPage: Int = 0,
    val totalPages: Int = 1,
    val progressPercent: Float = 0f,
    val lastOpenedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["documentId"])]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val pageIndex: Int,
    val title: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "annotations",
    indices = [Index(value = ["documentUri", "pageIndex"])]
)
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long? = null,
    val documentUri: String,
    val pageIndex: Int,
    val type: String, // HIGHLIGHT, UNDERLINE, STRIKETHROUGH, FREEHAND, TEXT, IMAGE, SHAPE, ARROW, COMMENT, STICKY_NOTE, STAMP, SIGNATURE
    val payloadJson: String,
    val colorArgb: Long = 0xFF00E5FF,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "signatures")
data class SignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val strokePathsJson: String,
    val isDefault: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_settings")
data class UserSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val animationProfile: String = "BALANCED",
    val darkTheme: Boolean = true,
    val defaultScrollVertical: Boolean = true,
    val continuousReading: Boolean = true,
    val autosaveEnabled: Boolean = true,
    val defaultCompression: String = "MEDIUM"
)

@Entity(tableName = "processing_history")
data class ProcessingHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationType: String,
    val inputSummary: String,
    val outputUriString: String?,
    val outputName: String,
    val status: String, // SUCCESS, FAILED
    val details: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
