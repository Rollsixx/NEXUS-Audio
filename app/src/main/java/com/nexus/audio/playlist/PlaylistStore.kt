package com.nexus.audio.playlist

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

internal class PlaylistStore(context: Context) : SQLiteOpenHelper(context, "nexus_playlists.db", null, 2) {
    override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE playlists (id TEXT PRIMARY KEY, name TEXT NOT NULL, updated INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE entries (playlist_id TEXT NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, uri TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(playlist_id, uri))")
        createIndexes(db)
        db.execSQL("INSERT INTO playlists VALUES ('favorites','Favorites',0)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { if(oldVersion<2)createIndexes(db) }
    private fun createIndexes(db:SQLiteDatabase){db.execSQL("CREATE INDEX IF NOT EXISTS entries_order ON entries(playlist_id,position)") }
    fun read(): List<Playlist> {
        val db = readableDatabase
        val entries = mutableMapOf<String, MutableList<String>>()
        db.query("entries", arrayOf("playlist_id","uri"), null,null,null,null,"playlist_id, position").use { c ->
            while (c.moveToNext()) entries.getOrPut(c.getString(0)) { mutableListOf() }.add(c.getString(1))
        }
        return db.query("playlists", arrayOf("id","name","updated"),null,null,null,null,"updated DESC").use { c ->
            buildList { while (c.moveToNext()) add(Playlist(c.getString(0), c.getString(1), entries[c.getString(0)]?.toList().orEmpty(), c.getLong(2))) }
        }
    }
    fun write(playlist: Playlist) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply { put("name",playlist.name); put("updated",playlist.updatedAt) }
            if (db.update("playlists",values,"id=?",arrayOf(playlist.id)) == 0) {
                values.put("id",playlist.id); db.insertOrThrow("playlists",null,values)
            }
            db.delete("entries","playlist_id=?",arrayOf(playlist.id))
            playlist.uris.distinct().forEachIndexed { index, uri ->
                db.insertOrThrow("entries",null,ContentValues().apply { put("playlist_id",playlist.id); put("uri",uri); put("position",index) })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun delete(id: String) {
        if (id != FAVORITES_ID) writableDatabase.delete("playlists","id=?",arrayOf(id))
    }
}
