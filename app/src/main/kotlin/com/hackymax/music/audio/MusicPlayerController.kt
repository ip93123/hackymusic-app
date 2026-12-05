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
  private const val PREFS_NAME = "musica_player_prefs"
  private val _state = MutableStateFlow(PlayerUiState())
  val state: StateFlow<PlayerUiState> = _state.asStateFlow()

  private val bitmapCache = ConcurrentHashMap<String, Bitmap>()
  private var prefsLoaded = false
  private var appCtx: Context? = null

  fun init(context: Context) {
    val ctx = context.applicationContext
    appCtx = ctx
    if (prefsLoaded) return
    prefsLoaded = true
    try {
      val sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val shuffle = sp.getBoolean("shuffle", false)
      val repName = sp.getString("repeat", RepeatMode.OFF.name)
      val repeat = RepeatMode.entries.firstOrNull { it.name == repName } ?: RepeatMode.OFF
      val presetName = sp.getString("dsp_preset", DspPreset.FLAT.name)
      val preset = DspPreset.entries.firstOrNull { it.name == presetName } ?: DspPreset.FLAT
      val eqBandsStr = sp.getString("dsp_eq_bands", null)
      val eqBands = eqBandsStr?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 10 }
        ?: preset.eqBandsDb
      val dsp = DspSettings(
        preset = preset,
        eqEnabled = sp.getBoolean("dsp_eq_enabled", false),
        eqBandsDb = eqBands,
        bassBoostStrength = sp.getInt("dsp_bass", 0).coerceIn(0, 1000),
        reverbPreset = sp.getInt("dsp_reverb", 0).coerceIn(0, 3),
        speed = sp.getFloat("dsp_speed", 1.0f).coerceIn(0.55f, 1.65f),
        pitch = sp.getFloat("dsp_pitch", 1.0f).coerceIn(0.65f, 1.45f),
        normalizeAudio = sp.getBoolean("dsp_norm", false),
        audio8dEnabled = sp.getBoolean("dsp_8d", false),
        crossfadeSeconds = sp.getInt("dsp_crossfade", 0).coerceIn(0, 12),
        visualizerEnabled = sp.getBoolean("dsp_visualizer", true)
      )
      _state.update { it.copy(shuffleEnabled = shuffle, repeatMode = repeat, dsp = dsp) }
    } catch (_: Exception) {}
  }

  private fun savePrefs(context: Context? = appCtx) {
    val ctx = context?.applicationContext ?: return
    val st = _state.value
    val d = st.dsp
    runCatching {
      ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        .putBoolean("shuffle", st.shuffleEnabled)
        .putString("repeat", st.repeatMode.name)
        .putString("dsp_preset", d.preset.name)
        .putBoolean("dsp_eq_enabled", d.eqEnabled)
        .putString("dsp_eq_bands", d.eqBandsDb.joinToString(","))
        .putInt("dsp_bass", d.bassBoostStrength)
        .putInt("dsp_reverb", d.reverbPreset)
        .putFloat("dsp_speed", d.speed)
        .putFloat("dsp_pitch", d.pitch)
        .putBoolean("dsp_norm", d.normalizeAudio)
        .putBoolean("dsp_8d", d.audio8dEnabled)
        .putInt("dsp_crossfade", d.crossfadeSeconds)
        .putBoolean("dsp_visualizer", d.visualizerEnabled)
        .apply()
    }
  }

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
    savePrefs()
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
    savePrefs()
  }

  fun updateDsp(context: Context, transform: (DspSettings) -> DspSettings) {
    appCtx = context.applicationContext
    val nextDsp = transform(_state.value.dsp)
    _state.update { it.copy(dsp = nextDsp) }
    savePrefs(context)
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
