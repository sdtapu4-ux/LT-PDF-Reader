package com.example.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DocumentEntity::class,
        RecentDocumentEntity::class,
        BookmarkEntity::class,
        AnnotationEntity::class,
        SignatureEntity::class,
        FolderEntity::class,
        AuthorizedFolderEntity::class,
        UserSettingsEntity::class,
        ProcessingHistoryEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class LtPdfDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun recentDocumentDao(): RecentDocumentDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun signatureDao(): SignatureDao
    abstract fun folderDao(): FolderDao
    abstract fun authorizedFolderDao(): AuthorizedFolderDao
    abstract fun userSettingsDao(): UserSettingsDao
    abstract fun processingHistoryDao(): ProcessingHistoryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN category TEXT NOT NULL DEFAULT 'PDF'")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN parentFolderUri TEXT")
                db.execSQL("ALTER TABLE documents ADD COLUMN folderName TEXT NOT NULL DEFAULT 'Local Vault'")
                db.execSQL("ALTER TABLE documents ADD COLUMN modifiedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE documents ADD COLUMN thumbnailPath TEXT")
                db.execSQL("ALTER TABLE documents ADD COLUMN lastOpenedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE documents ADD COLUMN sourceType TEXT NOT NULL DEFAULT 'IMPORTED'")
                db.execSQL("ALTER TABLE documents ADD COLUMN isCorrupted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_documents_parentFolderUri ON documents(parentFolderUri)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS authorized_folders (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        treeUriString TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        category TEXT NOT NULL DEFAULT 'CUSTOM',
                        hasAccess INTEGER NOT NULL DEFAULT 1,
                        pdfCount INTEGER NOT NULL DEFAULT 0,
                        lastScannedAt INTEGER NOT NULL DEFAULT 0,
                        addedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_authorized_folders_treeUriString ON authorized_folders(treeUriString)"
                )
            }
        }

        fun build(context: Context): LtPdfDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                LtPdfDatabase::class.java,
                "lt_pdf_reader.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration(dropAllTables = false)
                .build()
    }
}
