package ru.autorus.shizuku.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.content.ContentValues

class TranslationCache(context: Context) : SQLiteOpenHelper(context, "translations.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE translations (source TEXT PRIMARY KEY, translated TEXT NOT NULL, updated_at INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    @Synchronized fun get(source: String): String? {
        readableDatabase.rawQuery("SELECT translated FROM translations WHERE source = ?", arrayOf(source)).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    @Synchronized fun count(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM translations", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    @Synchronized fun clearAll() {
        writableDatabase.delete("translations", null, null)
    }

    @Synchronized fun put(source: String, translated: String) {
        val values = ContentValues().apply {
            put("source", source)
            put("translated", translated)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("translations", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }
}
