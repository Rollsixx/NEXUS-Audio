package com.nexus.audio.library

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

internal class LibraryCache(context: Context) : SQLiteOpenHelper(context, "nexus_library.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE tracks (uri TEXT PRIMARY KEY, title TEXT, artist TEXT, album TEXT, genre TEXT, folder TEXT, filename TEXT, duration INTEGER, added INTEGER, modified INTEGER, size INTEGER, mime TEXT, year INTEGER, track INTEGER, albumartist TEXT, albumid INTEGER, volume TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS tracks")
        onCreate(db)
    }
    fun read(): List<LibraryTrack> = readableDatabase.query("tracks", null, null, null, null, null, null).use { c ->
        buildList {
            while (c.moveToNext()) add(LibraryTrack(
                c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6),
                c.getLong(7), c.getLong(8), c.getLong(9), c.getLong(10), c.getString(11), c.getInt(12), c.getInt(13),
                c.getString(14), c.getLong(15), c.getString(16)
            ))
        }
    }
    fun replace(tracks: List<LibraryTrack>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("tracks", null, null)
            tracks.forEach { t ->
                db.insertOrThrow("tracks", null, ContentValues().apply {
                    put("uri", t.uri); put("title", t.title); put("artist", t.artist); put("album", t.album)
                    put("genre", t.genre); put("folder", t.folder); put("filename", t.fileName)
                    put("duration", t.durationMs); put("added", t.addedSeconds); put("modified", t.modifiedSeconds)
                    put("size", t.sizeBytes); put("mime", t.mimeType); put("year", t.year); put("track", t.trackNumber)
                    put("albumartist", t.albumArtist); put("albumid", t.albumId); put("volume", t.volume)
                })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
