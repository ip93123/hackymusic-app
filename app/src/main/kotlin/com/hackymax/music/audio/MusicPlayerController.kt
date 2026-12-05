package com.hackymax.music.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.hackymax.music.data.HackyMusicDb
import com.hackymax.music.model.DspPreset
import com.hackymax.music.model.DspSettings
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.PlayerUiState
import com.hackymax.music.model.RepeatMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

object MusicPlayerController {
  private val _state = MutableStateFlow(PlayerUiState())
  val state: StateFlow<PlayerUiState> = _state.asStateFlow()

  private val bitmapCache = ConcurrentHashMap<String, Bitmap>()

  internal fun updateState(transform: (PlayerUiState) -> PlayerUiState) {
    _state.update(transform)
  }

  fun playQueue(context: Context, tracks: List<MusicTrack>, startIndex: Int = 0) {
    if (tracks.isEmpty()) return
    val db = HackyMusicDb.get(context)
    val enriched = tracks.map { db.enrichTrack(it) }
    val idx = startIndex.coerceIn(0, enriched.lastIndex)
    _state.update {
      it.copy(
        queue = enriched,
        currentIndex = idx,
        currentTrack = enriched[idx],
        isLoading = true,
        errorMessage = null
      )
    }
    HackyMusicService.playQueueIndex(context, idx)
  }

  fun playSingleTrack(context: Context, track: MusicTrack) {
    playQueue(context, listOf(track), 0)
  }

  fun playNextInQueue(track: MusicTrack) {
    _state.update { st ->
      if (st.queue.isEmpty()) return@update st
      val insertAt = (st.currentIndex + 1).coerceIn(0, st.queue.size)
      val nextQ = st.queue.toMutableList().apply { add(insertAt, track) }
      st.copy(queue = nextQ)
    }
  }

  fun jumpToIndex(context: Context, index: Int) {
    val q = _state.value.queue
    if (index !in q.indices) return
    HackyMusicService.playQueueIndex(context, index)
  }

  fun removeFromQueue(index: Int) {
    _state.update { st ->
      if (index !in st.queue.indices || index == st.currentIndex) return@update st
      val nextQ = st.queue.toMutableList().apply { removeAt(index) }
      val nextIdx = if (index < st.currentIndex) st.currentIndex - 1 else st.currentIndex
      st.copy(queue = nextQ, currentIndex = nextIdx)
    }
  }

  fun togglePlayPause(context: Context) {
    HackyMusicService.sendAction(context, HackyMusicService.ACTION_TOGGLE)
  }

  fun skipNext(context: Context) {
    HackyMusicService.sendAction(context, HackyMusicService.ACTION_NEXT)
  }

  fun skipPrev(context: Context) {
    HackyMusicService.sendAction(context, HackyMusicService.ACTION_PREV)
  }

  fun seekTo(context: Context, positionMs: Long) {
    _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    HackyMusicService.seekTo(context, positionMs)
  }

  fun toggleShuffle() {
    _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
  }

  fun cycleRepeat() {
    _state.update { st ->
      val next = when (st.repeatMode) {
        RepeatMode.OFF -> RepeatMode.ALL
        RepeatMode.ALL -> RepeatMode.ONE
        RepeatMode.ONE -> RepeatMode.OFF
      }
      st.copy(repeatMode = next)
    }
  }

  fun updateDsp(context: Context, transform: (DspSettings) -> DspSettings) {
    val nextDsp = transform(_state.value.dsp)
    _state.update { it.copy(dsp = nextDsp) }
    HackyMusicService.applyDspNow(context)
  }

  fun applyDspPreset(context: Context, preset: DspPreset) {
    updateDsp(context) { cur ->
      cur.copy(
        preset = preset,
        eqEnabled = preset != DspPreset.FLAT,
        eqBandsDb = preset.eqBandsDb,
        bassBoostStrength = preset.bassBoost,
        reverbPreset = preset.reverbPreset,
        speed = preset.speed,
        pitch = preset.pitch,
        audio8dEnabled = preset.audio8d
      )
    }
  }

  fun setSleepTimer(context: Context, minutes: Int, stopAtEndOfTrack: Boolean = false) {
    HackyMusicService.setSleepTimer(context, minutes, stopAtEndOfTrack)
  }

  fun cancelSleepTimer(context: Context) {
    HackyMusicService.setSleepTimer(context, 0, false)
  }

  fun toggleFavoriteCurrent(context: Context): Boolean {
    val cur = _state.value.currentTrack ?: return false
    val fav = HackyMusicDb.get(context).toggleFavorite(cur)
    _state.update { st ->
      val updated = st.currentTrack?.copy(isFavorite = fav)
      val nextQ = st.queue.map { if (it.id == cur.id) it.copy(isFavorite = fav) else it }
      st.copy(currentTrack = updated, queue = nextQ)
    }
    return fav
  }

  fun refreshTrackOfflineStatus(trackId: String, downloaded: Boolean, filePath: String?) {
    _state.update { st ->
      val nextCur = if (st.currentTrack?.id == trackId) {
        st.currentTrack.copy(isOfflineDownloaded = downloaded, offlineFilePath = filePath)
      } else st.currentTrack
      val nextQ = st.queue.map {
        if (it.id == trackId) it.copy(isOfflineDownloaded = downloaded, offlineFilePath = filePath) else it
      }
      st.copy(currentTrack = nextCur, queue = nextQ)
    }
  }

  fun stopPlayback(context: Context) {
    HackyMusicService.sendAction(context, HackyMusicService.ACTION_STOP)
  }

  suspend fun loadArtworkBitmap(context: Context, urlOrUri: String?): Bitmap? = withContext(Dispatchers.IO) {
    if (urlOrUri.isNullOrBlank()) return@withContext null
    bitmapCache[urlOrUri]?.let { if (!it.isRecycled) return@withContext it }
    val bmp: Bitmap? = try {
      if (urlOrUri.startsWith("content://") || urlOrUri.startsWith("file://")) {
        context.contentResolver.openInputStream(Uri.parse(urlOrUri))?.use { stream ->
          BitmapFactory.decodeStream(stream)
        }
      } else if (urlOrUri.startsWith("http")) {
        val conn = (URL(urlOrUri).openConnection() as HttpURLConnection).apply {
          connectTimeout = 5000
          readTimeout = 5000
          setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        try {
          if (conn.responseCode == 200) {
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
          } else null
        } finally {
          conn.disconnect()
        }
      } else null
    } catch (_: Exception) {
      null
    }
    if (bmp != null) {
      if (bitmapCache.size > 48) bitmapCache.clear()
      bitmapCache[urlOrUri] = bmp
    }
    bmp
  }
}
