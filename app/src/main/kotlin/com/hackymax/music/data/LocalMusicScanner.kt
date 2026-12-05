package com.hackymax.music.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object LocalMusicScanner {
  private val ALBUM_ART_BASE = Uri.parse("content://media/external/audio/albumart")

  suspend fun scanDeviceAudio(context: Context): List<MusicTrack> = withContext(Dispatchers.IO) {
    val tracks = mutableListOf<MusicTrack>()
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
      MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    val projection = mutableListOf(
      MediaStore.Audio.Media._ID,
      MediaStore.Audio.Media.TITLE,
      MediaStore.Audio.Media.ARTIST,
      MediaStore.Audio.Media.ALBUM,
      MediaStore.Audio.Media.ALBUM_ID,
      MediaStore.Audio.Media.DURATION
    ).apply {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        add(MediaStore.Audio.Media.RELATIVE_PATH)
      } else {
        @Suppress("DEPRECATION")
        add(MediaStore.Audio.Media.DATA)
      }
    }.toTypedArray()

    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 10000"
    val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

    try {
      context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
        } else {
          @Suppress("DEPRECATION")
          cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
        }

        val db = HackyMusicDb.get(context)
        while (cursor.moveToNext()) {
          val mediaId = cursor.getLong(idCol)
          val title = cursor.getString(titleCol)?.trim().takeUnless { it.isNullOrBlank() } ?: "Unknown Track"
          val rawArtist = cursor.getString(artistCol)?.trim().orEmpty()
          val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "Local Artist" else rawArtist
          val album = cursor.getString(albumCol)?.trim().orEmpty()
          val albumId = cursor.getLong(albumIdCol)
          val duration = cursor.getLong(durCol).coerceAtLeast(0L)
          val rawPath = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
          val folder = rawPath.trimEnd('/').substringAfterLast('/').ifBlank { "Music" }

          val contentUri = ContentUris.withAppendedId(collection, mediaId).toString()
          val artUri = if (albumId > 0L) ContentUris.withAppendedId(ALBUM_ART_BASE, albumId).toString() else null

          val base = MusicTrack(
            id = "local:$mediaId",
            title = title,
            artist = artist,
            album = album,
            durationMs = duration,
            artworkUrl = artUri,
            source = TrackSource.LOCAL,
            localUri = contentUri,
            localFolder = folder
          )
          tracks.add(db.enrichTrack(base))
        }
      }
    } catch (_: SecurityException) {
      // Storage / READ_MEDIA_AUDIO permission not granted yet
    } catch (_: Exception) {}

    tracks
  }
}
