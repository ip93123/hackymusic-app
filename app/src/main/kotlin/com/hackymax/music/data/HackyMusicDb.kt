package com.hackymax.music.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.hackymax.music.model.ArtistStat
import com.hackymax.music.model.LyricsLine
import com.hackymax.music.model.LyricsResult
import com.hackymax.music.model.MusicPlaylist
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.TrackSource
import com.hackymax.music.model.TrackStat
import com.hackymax.music.model.WrappedStats
import java.io.File
import java.util.Calendar

class HackyMusicDb private constructor(context: Context) :
  SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

  companion object {
    private const val DB_NAME = "hackymusic.db"
    private const val DB_VERSION = 1

    @Volatile private var instance: HackyMusicDb? = null

    fun get(context: Context): HackyMusicDb =
      instance ?: synchronized(this) {
        instance ?: HackyMusicDb(context).also { instance = it }
      }
  }

  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS tracks (
        id TEXT PRIMARY KEY,
        title TEXT NOT NULL,
        artist TEXT NOT NULL,
        album TEXT NOT NULL DEFAULT '',
        duration_ms INTEGER NOT NULL DEFAULT 0,
        artwork_url TEXT,
        source TEXT NOT NULL DEFAULT 'YOUTUBE_MUSIC',
        local_uri TEXT,
        local_folder TEXT,
        offline_path TEXT,
        is_favorite INTEGER NOT NULL DEFAULT 0,
        spotify_id TEXT,
        isrc TEXT,
        updated_at INTEGER NOT NULL DEFAULT 0
      )
      """.trimIndent()
    )
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS playlists (
        id TEXT PRIMARY KEY,
        name TEXT NOT NULL,
        description TEXT NOT NULL DEFAULT '',
        artwork_url TEXT,
        source_label TEXT NOT NULL DEFAULT 'HackyMusic',
        created_at INTEGER NOT NULL DEFAULT 0
      )
      """.trimIndent()
    )
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS playlist_tracks (
        playlist_id TEXT NOT NULL,
        track_id TEXT NOT NULL,
        position INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (playlist_id, track_id)
      )
      """.trimIndent()
    )
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS lyrics_cache (
        track_id TEXT PRIMARY KEY,
        synced_lrc TEXT NOT NULL DEFAULT '',
        plain_lyrics TEXT NOT NULL DEFAULT '',
        provider TEXT NOT NULL DEFAULT 'LRCLIB',
        is_instrumental INTEGER NOT NULL DEFAULT 0,
        updated_at INTEGER NOT NULL DEFAULT 0
      )
      """.trimIndent()
    )
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS play_history (
        row_id INTEGER PRIMARY KEY AUTOINCREMENT,
        track_id TEXT NOT NULL,
        artist TEXT NOT NULL,
        played_at INTEGER NOT NULL,
        listened_ms INTEGER NOT NULL DEFAULT 0
      )
      """.trimIndent()
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_played_at ON play_history(played_at)")
    db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_track ON play_history(track_id)")
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

  fun upsertTrack(track: MusicTrack) {
    val existing = getTrack(track.id)
    val cv = ContentValues().apply {
      put("id", track.id)
      put("title", track.title)
      put("artist", track.artist)
      put("album", track.album)
      put("duration_ms", if (track.durationMs > 0L) track.durationMs else (existing?.durationMs ?: 0L))
      put("artwork_url", track.artworkUrl ?: existing?.artworkUrl)
      put("source", track.source.name)
      put("local_uri", track.localUri ?: existing?.localUri)
      put("local_folder", track.localFolder ?: existing?.localFolder)
      put("offline_path", track.offlineFilePath ?: existing?.offlineFilePath)
      put("is_favorite", if (track.isFavorite || existing?.isFavorite == true) 1 else 0)
      put("spotify_id", track.spotifyId ?: existing?.spotifyId)
      put("isrc", track.isrc ?: existing?.isrc)
      put("updated_at", System.currentTimeMillis())
    }
    writableDatabase.insertWithOnConflict("tracks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
  }

  fun getTrack(id: String): MusicTrack? {
    readableDatabase.rawQuery("SELECT * FROM tracks WHERE id = ? LIMIT 1", arrayOf(id)).use { c ->
      if (c.moveToFirst()) return cursorToTrack(c)
    }
    return null
  }

  fun toggleFavorite(track: MusicTrack): Boolean {
    val existing = getTrack(track.id)
    val nextFav = !(existing?.isFavorite ?: track.isFavorite)
    upsertTrack(track.copy(isFavorite = nextFav))
    val cv = ContentValues().apply { put("is_favorite", if (nextFav) 1 else 0) }
    writableDatabase.update("tracks", cv, "id = ?", arrayOf(track.id))
    return nextFav
  }

  fun isFavorite(trackId: String): Boolean {
    readableDatabase.rawQuery("SELECT is_favorite FROM tracks WHERE id = ? LIMIT 1", arrayOf(trackId)).use { c ->
      return c.moveToFirst() && c.getInt(0) == 1
    }
  }

  fun getFavorites(): List<MusicTrack> {
    val list = mutableListOf<MusicTrack>()
    readableDatabase.rawQuery("SELECT * FROM tracks WHERE is_favorite = 1 ORDER BY updated_at DESC", null).use { c ->
      while (c.moveToNext()) list.add(cursorToTrack(c))
    }
    return list
  }

  fun markDownloaded(track: MusicTrack, filePath: String) {
    upsertTrack(track.copy(isOfflineDownloaded = true, offlineFilePath = filePath))
    val cv = ContentValues().apply {
      put("offline_path", filePath)
      put("updated_at", System.currentTimeMillis())
    }
    writableDatabase.update("tracks", cv, "id = ?", arrayOf(track.id))
  }

  fun removeDownload(trackId: String) {
    getTrack(trackId)?.offlineFilePath?.let { path ->
      runCatching { File(path).delete() }
    }
    val cv = ContentValues().apply { putNull("offline_path") }
    writableDatabase.update("tracks", cv, "id = ?", arrayOf(trackId))
  }

  fun getDownloadedTracks(): List<MusicTrack> {
    val list = mutableListOf<MusicTrack>()
    readableDatabase.rawQuery(
      "SELECT * FROM tracks WHERE offline_path IS NOT NULL AND offline_path != '' ORDER BY updated_at DESC",
      null
    ).use { c ->
      while (c.moveToNext()) {
        val t = cursorToTrack(c)
        if (!t.offlineFilePath.isNullOrBlank() && File(t.offlineFilePath).exists()) {
          list.add(t)
        }
      }
    }
    return list
  }

  fun enrichTrack(track: MusicTrack): MusicTrack {
    val stored = getTrack(track.id) ?: return track
    val offlineExists = !stored.offlineFilePath.isNullOrBlank() && File(stored.offlineFilePath).exists()
    return track.copy(
      isFavorite = stored.isFavorite,
      isOfflineDownloaded = offlineExists,
      offlineFilePath = if (offlineExists) stored.offlineFilePath else null,
      durationMs = if (track.durationMs > 0L) track.durationMs else stored.durationMs,
      artworkUrl = track.artworkUrl ?: stored.artworkUrl
    )
  }

  fun createOrUpdatePlaylist(playlist: MusicPlaylist, tracks: List<MusicTrack>) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      val cv = ContentValues().apply {
        put("id", playlist.id)
        put("name", playlist.name)
        put("description", playlist.description)
        put("artwork_url", playlist.artworkUrl ?: tracks.firstOrNull()?.bestArtworkUrl)
        put("source_label", playlist.sourceLabel)
        put("created_at", playlist.createdAtMs)
      }
      db.insertWithOnConflict("playlists", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
      db.delete("playlist_tracks", "playlist_id = ?", arrayOf(playlist.id))
      tracks.forEachIndexed { idx, track ->
        upsertTrack(track)
        val pt = ContentValues().apply {
          put("playlist_id", playlist.id)
          put("track_id", track.id)
          put("position", idx)
        }
        db.insertWithOnConflict("playlist_tracks", null, pt, SQLiteDatabase.CONFLICT_REPLACE)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun addTrackToPlaylist(playlistId: String, track: MusicTrack) {
    upsertTrack(track)
    var maxPos = 0
    readableDatabase.rawQuery(
      "SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlist_id = ?",
      arrayOf(playlistId)
    ).use { c -> if (c.moveToFirst()) maxPos = c.getInt(0) }
    val pt = ContentValues().apply {
      put("playlist_id", playlistId)
      put("track_id", track.id)
      put("position", maxPos)
    }
    writableDatabase.insertWithOnConflict("playlist_tracks", null, pt, SQLiteDatabase.CONFLICT_REPLACE)
  }

  fun deletePlaylist(playlistId: String) {
    writableDatabase.delete("playlist_tracks", "playlist_id = ?", arrayOf(playlistId))
    writableDatabase.delete("playlists", "id = ?", arrayOf(playlistId))
  }

  fun getPlaylists(): List<MusicPlaylist> {
    val list = mutableListOf<MusicPlaylist>()
    val sql = """
      SELECT p.id, p.name, p.description, p.artwork_url, p.source_label, p.created_at,
             (SELECT COUNT(*) FROM playlist_tracks pt WHERE pt.playlist_id = p.id) AS cnt
      FROM playlists p ORDER BY p.created_at DESC
    """.trimIndent()
    readableDatabase.rawQuery(sql, null).use { c ->
      while (c.moveToNext()) {
        list.add(
          MusicPlaylist(
            id = c.getString(0),
            name = c.getString(1),
            description = c.getString(2).orEmpty(),
            artworkUrl = c.getString(3),
            sourceLabel = c.getString(4).orEmpty().ifBlank { "HackyMusic" },
            createdAtMs = c.getLong(5),
            trackCount = c.getInt(6)
          )
        )
      }
    }
    return list
  }

  fun getPlaylistTracks(playlistId: String): List<MusicTrack> {
    val list = mutableListOf<MusicTrack>()
    val sql = """
      SELECT t.* FROM tracks t
      INNER JOIN playlist_tracks pt ON pt.track_id = t.id
      WHERE pt.playlist_id = ?
      ORDER BY pt.position ASC
    """.trimIndent()
    readableDatabase.rawQuery(sql, arrayOf(playlistId)).use { c ->
      while (c.moveToNext()) list.add(cursorToTrack(c))
    }
    return list
  }

  fun recordPlay(track: MusicTrack, listenedMs: Long) {
    upsertTrack(track)
    val cv = ContentValues().apply {
      put("track_id", track.id)
      put("artist", track.artist.ifBlank { "Unknown Artist" })
      put("played_at", System.currentTimeMillis())
      put("listened_ms", listenedMs.coerceAtLeast(15_000L))
    }
    writableDatabase.insert("play_history", null, cv)
  }

  fun getRecentlyPlayed(limit: Int = 20): List<MusicTrack> {
    val list = mutableListOf<MusicTrack>()
    val sql = """
      SELECT t.* FROM tracks t
      INNER JOIN (
        SELECT track_id, MAX(played_at) AS last_at FROM play_history GROUP BY track_id
      ) h ON h.track_id = t.id
      ORDER BY h.last_at DESC LIMIT ?
    """.trimIndent()
    readableDatabase.rawQuery(sql, arrayOf(limit.toString())).use { c ->
      while (c.moveToNext()) list.add(cursorToTrack(c))
    }
    return list
  }

  fun getWrappedStats(daysBack: Int?, rangeLabel: String): WrappedStats {
    val sinceMs = if (daysBack != null) {
      System.currentTimeMillis() - daysBack.toLong() * 24L * 3600L * 1000L
    } else 0L
    val where = if (sinceMs > 0L) "WHERE played_at >= ?" else ""
    val args = if (sinceMs > 0L) arrayOf(sinceMs.toString()) else emptyArray()

    var totalPlays = 0
    var totalListenMs = 0L
    var uniqueTracks = 0
    var uniqueArtists = 0
    readableDatabase.rawQuery(
      "SELECT COUNT(*), COALESCE(SUM(listened_ms), 0), COUNT(DISTINCT track_id), COUNT(DISTINCT artist) FROM play_history $where",
      args
    ).use { c ->
      if (c.moveToFirst()) {
        totalPlays = c.getInt(0)
        totalListenMs = c.getLong(1)
        uniqueTracks = c.getInt(2)
        uniqueArtists = c.getInt(3)
      }
    }

    // Peak listening hour
    val hourBuckets = IntArray(24)
    val cal = Calendar.getInstance()
    readableDatabase.rawQuery("SELECT played_at FROM play_history $where", args).use { c ->
      while (c.moveToNext()) {
        cal.timeInMillis = c.getLong(0)
        hourBuckets[cal.get(Calendar.HOUR_OF_DAY)]++
      }
    }
    val peakHour = hourBuckets.indices.maxByOrNull { hourBuckets[it] } ?: 21

    val topArtists = mutableListOf<ArtistStat>()
    readableDatabase.rawQuery(
      "SELECT artist, COUNT(*) AS cnt, COALESCE(SUM(listened_ms), 0) AS ms FROM play_history $where GROUP BY artist ORDER BY ms DESC, cnt DESC LIMIT 8",
      args
    ).use { c ->
      while (c.moveToNext()) {
        topArtists.add(ArtistStat(c.getString(0), c.getInt(1), c.getLong(2)))
      }
    }

    val topTracks = mutableListOf<TrackStat>()
    val topTrackSql = """
      SELECT t.*, COUNT(h.row_id) AS cnt, COALESCE(SUM(h.listened_ms), 0) AS ms
      FROM play_history h
      INNER JOIN tracks t ON t.id = h.track_id
      $where
      GROUP BY h.track_id
      ORDER BY cnt DESC, ms DESC
      LIMIT 10
    """.trimIndent()
    readableDatabase.rawQuery(topTrackSql, args).use { c ->
      val cntIdx = c.columnCount - 2
      val msIdx = c.columnCount - 1
      while (c.moveToNext()) {
        topTracks.add(TrackStat(cursorToTrack(c), c.getInt(cntIdx), c.getLong(msIdx)))
      }
    }

    return WrappedStats(
      rangeLabel = rangeLabel,
      totalPlays = totalPlays,
      totalListenMs = totalListenMs,
      uniqueTracks = uniqueTracks,
      uniqueArtists = uniqueArtists,
      peakHour = peakHour,
      topArtists = topArtists,
      topTracks = topTracks
    )
  }

  fun saveLyrics(trackId: String, syncedLrc: String, plainLyrics: String, provider: String, instrumental: Boolean) {
    val cv = ContentValues().apply {
      put("track_id", trackId)
      put("synced_lrc", syncedLrc)
      put("plain_lyrics", plainLyrics)
      put("provider", provider)
      put("is_instrumental", if (instrumental) 1 else 0)
      put("updated_at", System.currentTimeMillis())
    }
    writableDatabase.insertWithOnConflict("lyrics_cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
  }

  fun getCachedLyrics(trackId: String, lrcParser: (String) -> List<LyricsLine>): LyricsResult? {
    readableDatabase.rawQuery(
      "SELECT synced_lrc, plain_lyrics, provider, is_instrumental FROM lyrics_cache WHERE track_id = ? LIMIT 1",
      arrayOf(trackId)
    ).use { c ->
      if (c.moveToFirst()) {
        val rawSynced = c.getString(0).orEmpty()
        val plain = c.getString(1).orEmpty()
        val provider = c.getString(2).orEmpty().ifBlank { "LRCLIB" }
        val inst = c.getInt(3) == 1
        return LyricsResult(
          trackId = trackId,
          syncedLines = if (rawSynced.isNotBlank()) lrcParser(rawSynced) else emptyList(),
          plainLyrics = plain,
          provider = provider,
          isInstrumental = inst
        )
      }
    }
    return null
  }

  private fun cursorToTrack(c: android.database.Cursor): MusicTrack {
    val offlinePath = c.getString(c.getColumnIndexOrThrow("offline_path"))
    val offlineOk = !offlinePath.isNullOrBlank() && File(offlinePath).exists()
    val srcStr = c.getString(c.getColumnIndexOrThrow("source")).orEmpty()
    val src = runCatching { TrackSource.valueOf(srcStr) }.getOrDefault(TrackSource.YOUTUBE_MUSIC)
    return MusicTrack(
      id = c.getString(c.getColumnIndexOrThrow("id")),
      title = c.getString(c.getColumnIndexOrThrow("title")),
      artist = c.getString(c.getColumnIndexOrThrow("artist")),
      album = c.getString(c.getColumnIndexOrThrow("album")).orEmpty(),
      durationMs = c.getLong(c.getColumnIndexOrThrow("duration_ms")),
      artworkUrl = c.getString(c.getColumnIndexOrThrow("artwork_url")),
      source = src,
      localUri = c.getString(c.getColumnIndexOrThrow("local_uri")),
      localFolder = c.getString(c.getColumnIndexOrThrow("local_folder")),
      isOfflineDownloaded = offlineOk,
      offlineFilePath = if (offlineOk) offlinePath else null,
      isFavorite = c.getInt(c.getColumnIndexOrThrow("is_favorite")) == 1,
      spotifyId = c.getString(c.getColumnIndexOrThrow("spotify_id")),
      isrc = c.getString(c.getColumnIndexOrThrow("isrc"))
    )
  }
}
