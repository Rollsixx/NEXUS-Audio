package com.nexus.audio.qa

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nexus.audio.backup.*
import com.nexus.audio.playlist.PlaylistStore
import com.nexus.audio.analytics.ListeningStore
import com.nexus.audio.analytics.ListeningPeriod
import com.nexus.audio.intelligence.AnalysisStore
import com.nexus.audio.lyrics.LyricsRepository
import com.nexus.audio.lyrics.StoredLyrics
import org.json.JSONArray
import org.junit.*
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class StorageIntegrationTest {
    // Namespace every database/preference and file directory away from real user data.
    private val c:Context by lazy {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        object:ContextWrapper(base){
            private fun scoped(value:String)="qa19_"+value
            override fun getSharedPreferences(name:String,mode:Int)=base.getSharedPreferences(scoped(name),mode)
            override fun getDatabasePath(name:String)=base.getDatabasePath(scoped(name))
            override fun deleteDatabase(name:String)=base.deleteDatabase(scoped(name))
            override fun openOrCreateDatabase(name:String,mode:Int,factory:SQLiteDatabase.CursorFactory?)=base.openOrCreateDatabase(scoped(name),mode,factory)
            override fun openOrCreateDatabase(name:String,mode:Int,factory:SQLiteDatabase.CursorFactory?,errorHandler:DatabaseErrorHandler?)=base.openOrCreateDatabase(scoped(name),mode,factory,errorHandler)
            override fun getFilesDir()=File(base.filesDir,"qa19").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(base.noBackupFilesDir,"qa19").apply{mkdirs()}
        }
    }
    private val uri="content://media/external/audio/media/123"
    private val groups=BackupGroup.entries.toSet()
    @Before fun setup(){
        Assert.assertTrue(c.getDatabasePath("nexus_playlists.db").name.startsWith("qa19_"))
        clean()
    }
    @After fun clean(){
        listOf("nexus_playlists.db","nexus_listening.db","nexus_analysis.db","nexus_library.db").forEach{c.deleteDatabase(it)}
        listOf("nexus_ui","nexus_library","nexus_playback_session","nexus_dsp","nexus_audiophile","nexus_eq_presets","nexus_headphones","nexus_lyrics","nexus_listening_privacy","nexus_studio_notes","nexus_restore_outcome").forEach{c.getSharedPreferences(it,0).edit().clear().commit()}
        File(c.filesDir,"lyrics").deleteRecursively()
        listOf("nexus-restore.pending","nexus-restore.rollback").forEach{android.util.AtomicFile(File(c.noBackupFilesDir,it)).delete()}
    }
    @Test fun roundTripSelectiveRestoreAndReset(){
        val repo=BackupRepository(c)
        c.getSharedPreferences("nexus_ui",0).edit().putBoolean("show_mini",false).commit()
        LyricsRepository(c).apply{save(uri,StoredLyrics("[00:01] test","QA"));setOffset(uri,250)}
        PlaylistStore(c).use{h->h.writableDatabase.execSQL("INSERT INTO entries VALUES ('favorites',?,0)",arrayOf(uri))}
        val archive=BackupFormat.decode(BackupFormat.encode(repo.snapshot(groups)))
        repo.validate(archive)
        repo.apply(repo.empty(groups))
        Assert.assertNull(LyricsRepository(c).load(uri))
        repo.apply(archive.filterKeys{it in setOf(BackupGroup.LYRICS,BackupGroup.PLAYLISTS)})
        Assert.assertEquals(250L,LyricsRepository(c).load(uri)?.offset)
        Assert.assertEquals(listOf(uri),PlaylistStore(c).use{it.read().first{p->p.id=="favorites"}.uris})
        Assert.assertTrue(c.getSharedPreferences("nexus_ui",0).getBoolean("show_mini",true))
        repo.apply(archive)
        Assert.assertFalse(c.getSharedPreferences("nexus_ui",0).getBoolean("show_mini",true))
    }
    @Test fun stagedRestoreAndRollbackOnConstraintFailure(){
        val repo=BackupRepository(c)
        val prefs=c.getSharedPreferences("nexus_ui",0)
        prefs.edit().putBoolean("show_mini",false).commit()
        val data=repo.empty(linkedSetOf(BackupGroup.SETTINGS,BackupGroup.PLAYLISTS))
        data.getValue(BackupGroup.PLAYLISTS).getJSONObject("tables").getJSONArray("entries")
            .put(JSONArray().put("missing-parent").put(uri).put(0))
        BackupRuntime.stage(c,data)
        Assert.assertTrue(BackupRuntime.recover(c))
        Assert.assertFalse(prefs.getBoolean("show_mini",true))
        Assert.assertFalse(BackupRuntime.hasPending(c))
        Assert.assertTrue(BackupRuntime.notice(c).orEmpty().contains("did not complete"))
        BackupRuntime.stage(c,repo.empty(setOf(BackupGroup.SETTINGS)))
        Assert.assertTrue(BackupRuntime.recover(c))
        Assert.assertTrue(prefs.getBoolean("show_mini",true))
    }
    @Test fun playlistV1MigrationPreservesRows(){
        val file=c.getDatabasePath("nexus_playlists.db");file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file,null).use{db->
            db.execSQL("CREATE TABLE playlists (id TEXT PRIMARY KEY, name TEXT NOT NULL, updated INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE entries (playlist_id TEXT NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, uri TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(playlist_id, uri))")
            db.execSQL("INSERT INTO playlists VALUES ('favorites','Favorites',0)")
            db.execSQL("INSERT INTO entries VALUES ('favorites',?,0)",arrayOf(uri))
            db.version=1
        }
        PlaylistStore(c).use{h->
            Assert.assertEquals(listOf(uri),h.read().single().uris)
            Assert.assertEquals(2,h.readableDatabase.version)
            h.readableDatabase.rawQuery("SELECT name FROM sqlite_master WHERE name='entries_order'",null).use{Assert.assertTrue(it.moveToFirst())}
        }
    }
    @Test fun analyticsV1MigrationPreservesHistory(){
        val file=c.getDatabasePath("nexus_listening.db");file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file,null).use{db->
            db.execSQL("CREATE TABLE slices(session TEXT NOT NULL, uri TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, day TEXT NOT NULL, hour INTEGER NOT NULL, started INTEGER NOT NULL, ended INTEGER NOT NULL, millis INTEGER NOT NULL, plays INTEGER NOT NULL, skips INTEGER NOT NULL, PRIMARY KEY(session,day,hour))")
            db.execSQL("CREATE INDEX slices_day ON slices(day)")
            db.execSQL("CREATE INDEX slices_uri ON slices(uri,day)")
            db.execSQL("INSERT INTO slices VALUES ('s',?,'Song','Artist','Album','2026-01-01',0,0,30000,30000,1,0)",arrayOf(uri))
            db.version=1
        }
        ListeningStore(c).use{h->
            Assert.assertEquals(30000L,h.summary(ListeningPeriod.ALL,LocalDate.parse("2026-01-01")).millis)
            Assert.assertEquals(2,h.readableDatabase.version)
            h.readableDatabase.rawQuery("SELECT name FROM sqlite_master WHERE name='slices_day_hour'",null).use{Assert.assertTrue(it.moveToFirst())}
        }
    }
    @Test fun invalidArchiveRejectedBeforeMutation(){
        val repo=BackupRepository(c)
        val data=repo.empty(setOf(BackupGroup.LYRICS))
        data.getValue(BackupGroup.LYRICS).getJSONObject("lyrics").put("../outside.json",org.json.JSONObject())
        Assert.assertTrue(runCatching{BackupRuntime.stage(c,data)}.isFailure)
        Assert.assertFalse(BackupRuntime.hasPending(c))
    }
}
