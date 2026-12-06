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
        UserSettingsEntity::class,
        ProcessingHistoryEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class LtPdfDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun recentDocumentDao(): RecentDocumentDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun signatureDao(): SignatureDao
    abstract fun folderDao(): FolderDao
    abstract fun userSettingsDao(): UserSettingsDao
    abstract fun processingHistoryDao(): ProcessingHistoryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN category TEXT NOT NULL DEFAULT 'PDF'")
            }
        }

        fun build(context: Context): LtPdfDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                LtPdfDatabase::class.java,
                "lt_pdf_reader.db"
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration(dropAllTables = false)
                .build()
    }
}
