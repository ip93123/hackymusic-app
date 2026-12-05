package com.hackymax.music.audio

import android.content.Context
import com.hackymax.music.data.HackyMusicDb
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.network.LyricsClient
import com.hackymax.music.network.YtMusicClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object OfflineVaultManager {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
  val downloadProgress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

  private fun vaultDir(context: Context): File =
    File(context.filesDir, "vault").apply { if (!exists()) mkdirs() }

  fun downloadTrack(context: Context, track: MusicTrack, onDone: (Boolean) -> Unit = {}) {
    if (track.isLocal) {
      onDone(true)
      return
    }
    val vid = track.youtubeId ?: run {
      onDone(false)
      return
    }
    if (_progress.value.containsKey(track.id)) return
    _progress.update { it + (track.id to 0.02f) }

    scope.launch {
      var success = false
      val outFile = File(vaultDir(context), "${track.id}.m4a")
      val tmpFile = File(vaultDir(context), "${track.id}.part")
      try {
        val candidates = YtMusicClient.resolveAudioStreams(vid)
        for (cand in candidates) {
          if (downloadWithChunkedRange(cand.url, cand.userAgent, tmpFile) { pct ->
              _progress.update { it + (track.id to pct.coerceIn(0.02f, 0.99f)) }
            }
          ) {
            if (outFile.exists()) outFile.delete()
            tmpFile.renameTo(outFile)
            HackyMusicDb.get(context).markDownloaded(track, outFile.absolutePath)
            MusicPlayerController.refreshTrackOfflineStatus(track.id, true, outFile.absolutePath)
            // Also cache synced lyrics for offline viewing
            runCatching { LyricsClient.fetchLyrics(context, track) }
            success = true
            break
          }
        }
      } catch (_: Exception) {
        runCatching { tmpFile.delete() }
      } finally {
        _progress.update { it - track.id }
        onDone(success)
      }
    }
  }

  fun removeDownload(context: Context, trackId: String) {
    HackyMusicDb.get(context).removeDownload(trackId)
    MusicPlayerController.refreshTrackOfflineStatus(trackId, false, null)
  }

  private fun downloadWithChunkedRange(
    urlStr: String,
    userAgent: String,
    dest: File,
    onProgress: (Float) -> Unit
  ): Boolean {
    val chunkSize = 512L * 1024L
    var downloaded = 0L
    var totalSize = -1L
    if (dest.exists()) dest.delete()

    FileOutputStream(dest).use { fos ->
      while (totalSize <= 0L || downloaded < totalSize) {
        val end = if (totalSize > 0L) minOf(downloaded + chunkSize - 1L, totalSize - 1L) else (downloaded + chunkSize - 1L)
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 10_000
          readTimeout = 12_000
          setRequestProperty("User-Agent", userAgent)
          setRequestProperty("Range", "bytes=$downloaded-$end")
        }
        try {
          val code = conn.responseCode
          if (code != 206 && code != 200) return false
          if (totalSize <= 0L) {
            val cr = conn.getHeaderField("Content-Range")
            totalSize = cr?.substringAfter('/')?.toLongOrNull() ?: conn.contentLengthLong
          }
          val buf = ByteArray(16384)
          var chunkBytes = 0L
          conn.inputStream.use { input ->
            while (true) {
              val n = input.read(buf)
              if (n <= 0) break
              fos.write(buf, 0, n)
              downloaded += n
              chunkBytes += n
            }
          }
          if (totalSize > 0L) {
            onProgress(downloaded.toFloat() / totalSize.toFloat())
          }
          if (code == 200 || chunkBytes == 0L) break
        } finally {
          conn.disconnect()
        }
      }
    }
    return dest.exists() && dest.length() > 16_384L
  }
}
