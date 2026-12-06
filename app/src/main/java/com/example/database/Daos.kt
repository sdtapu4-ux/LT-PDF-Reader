package com.example.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE isTrashed = 0 ORDER BY modifiedAt DESC, updatedAt DESC")
    fun observeActiveDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isFavorite = 1 AND isTrashed = 0 ORDER BY modifiedAt DESC, updatedAt DESC")
    fun observeFavorites(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isTrashed = 1 ORDER BY trashedAt DESC")
    fun observeTrashedDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents")
    suspend fun getAllDocuments(): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE parentFolderUri = :parentUri")
    suspend fun getByParentFolderUri(parentUri: String): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE sourceType = :sourceType")
    suspend fun getBySourceType(sourceType: String): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE uriString = :uri LIMIT 1")
    suspend fun getByUri(uri: String): DocumentEntity?

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(document: DocumentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(documents: List<DocumentEntity>): List<Long>

    @Update
    suspend fun update(document: DocumentEntity)

    @Query("UPDATE documents SET isFavorite = :favorite, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET displayName = :newName, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, newName: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET folderId = :folderId, updatedAt = :now WHERE id = :id")
    suspend fun assignFolder(id: Long, folderId: Long?, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET lastOpenedPage = :page, lastOpenedAt = :now, updatedAt = :now WHERE uriString = :uri")
    suspend fun updateProgress(uri: String, page: Int, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET pageCount = :pageCount, thumbnailPath = :thumbnailPath, isCorrupted = :isCorrupted WHERE uriString = :uri")
    suspend fun updateInspectedMetadata(uri: String, pageCount: Int, thumbnailPath: String?, isCorrupted: Boolean)

    @Query("UPDATE documents SET thumbnailPath = :thumbnailPath WHERE uriString = :uri")
    suspend fun updateThumbnailPath(uri: String, thumbnailPath: String?)

    @Query("UPDATE documents SET isTrashed = 1, trashedAt = :now WHERE id = :id")
    suspend fun moveToTrash(id: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET isTrashed = 0, trashedAt = NULL WHERE id = :id")
    suspend fun restoreFromTrash(id: Long)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deletePermanently(id: Long)

    @Query("DELETE FROM documents WHERE uriString = :uri")
    suspend fun deleteByUri(uri: String)
}

@Dao
interface AuthorizedFolderDao {
    @Query("SELECT * FROM authorized_folders ORDER BY addedAt ASC")
    fun observeAll(): Flow<List<AuthorizedFolderEntity>>

    @Query("SELECT * FROM authorized_folders ORDER BY addedAt ASC")
    suspend fun getAll(): List<AuthorizedFolderEntity>

    @Query("SELECT * FROM authorized_folders WHERE treeUriString = :treeUri LIMIT 1")
    suspend fun getByTreeUri(treeUri: String): AuthorizedFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: AuthorizedFolderEntity): Long

    @Query("UPDATE authorized_folders SET hasAccess = :hasAccess WHERE treeUriString = :treeUri")
    suspend fun updateAccess(treeUri: String, hasAccess: Boolean)

    @Query("UPDATE authorized_folders SET hasAccess = :hasAccess, pdfCount = :pdfCount, lastScannedAt = :scannedAt WHERE treeUriString = :treeUri")
    suspend fun updateScanStats(treeUri: String, hasAccess: Boolean, pdfCount: Int, scannedAt: Long)

    @Query("DELETE FROM authorized_folders WHERE treeUriString = :treeUri")
    suspend fun deleteByTreeUri(treeUri: String)
}

@Dao
interface RecentDocumentDao {
    @Query("SELECT * FROM recent_documents ORDER BY lastOpenedAt DESC LIMIT 20")
    fun observeRecent(): Flow<List<RecentDocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recent: RecentDocumentEntity)

    @Query("DELETE FROM recent_documents WHERE uriString = :uri")
    suspend fun removeByUri(uri: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE documentId = :documentId ORDER BY pageIndex ASC")
    fun observeForDocument(documentId: Long): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotations WHERE documentUri = :uri ORDER BY pageIndex ASC, createdAt ASC")
    fun observeForUri(uri: String): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE documentUri = :uri ORDER BY pageIndex ASC, createdAt ASC")
    suspend fun getForUri(uri: String): List<AnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(annotation: AnnotationEntity): Long

    @Update
    suspend fun update(annotation: AnnotationEntity)

    @Query("DELETE FROM annotations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM annotations WHERE documentUri = :uri")
    suspend fun clearForUri(uri: String)
}

@Dao
interface SignatureDao {
    @Query("SELECT * FROM signatures ORDER BY isDefault DESC, createdAt DESC")
    fun observeSignatures(): Flow<List<SignatureEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(signature: SignatureEntity): Long

    @Query("UPDATE signatures SET isDefault = (id = :id)")
    suspend fun setDefault(id: Long)

    @Delete
    suspend fun delete(signature: SignatureEntity)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: FolderEntity): Long

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface UserSettingsDao {
    @Query("SELECT * FROM user_settings WHERE id = 1")
    fun observeSettings(): Flow<UserSettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(settings: UserSettingsEntity)
}

@Dao
interface ProcessingHistoryDao {
    @Query("SELECT * FROM processing_history ORDER BY timestamp DESC LIMIT 50")
    fun observeHistory(): Flow<List<ProcessingHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ProcessingHistoryEntity): Long

    @Query("DELETE FROM processing_history")
    suspend fun clear()
}
