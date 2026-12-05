package com.hackymax.music.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.hackymax.music.MainActivity
import com.hackymax.music.R
import com.hackymax.music.data.HackyMusicDb
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.RepeatMode
import com.hackymax.music.network.ResolvedStreamCandidate
import com.hackymax.music.network.YtMusicClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random

@OptIn(UnstableApi::class)
class HackyMusicService : Service() {

  companion object {
    const val CHANNEL_ID = "hackymusic_playback_v1"
    const val NOTIF_ID = 4101

    const val ACTION_PLAY_INDEX = "com.hackymax.music.PLAY_INDEX"
    const val ACTION_TOGGLE = "com.hackymax.music.TOGGLE"
    const val ACTION_NEXT = "com.hackymax.music.NEXT"
    const val ACTION_PREV = "com.hackymax.music.PREV"
    const val ACTION_SEEK = "com.hackymax.music.SEEK"
    const val ACTION_APPLY_DSP = "com.hackymax.music.APPLY_DSP"
    const val ACTION_SLEEP_TIMER = "com.hackymax.music.SLEEP_TIMER"
    const val ACTION_STOP = "com.hackymax.music.STOP"

    const val EXTRA_INDEX = "extra_index"
    const val EXTRA_SEEK_MS = "extra_seek_ms"
    const val EXTRA_SLEEP_MIN = "extra_sleep_min"
    const val EXTRA_SLEEP_END_TRACK = "extra_sleep_end_track"

    fun playQueueIndex(context: Context, index: Int) {
      startSafe(context, Intent(context, HackyMusicService::class.java).apply {
        action = ACTION_PLAY_INDEX
        putExtra(EXTRA_INDEX, index)
      })
    }

    fun sendAction(context: Context, action: String) {
      startSafe(context, Intent(context, HackyMusicService::class.java).apply { this.action = action })
    }

    fun seekTo(context: Context, posMs: Long) {
      startSafe(context, Intent(context, HackyMusicService::class.java).apply {
        action = ACTION_SEEK
        putExtra(EXTRA_SEEK_MS, posMs.coerceAtLeast(0L))
      })
    }

    fun applyDspNow(context: Context) {
      startSafe(context, Intent(context, HackyMusicService::class.java).apply { action = ACTION_APPLY_DSP })
    }

    fun setSleepTimer(context: Context, minutes: Int, stopAtEnd: Boolean) {
      startSafe(context, Intent(context, HackyMusicService::class.java).apply {
        action = ACTION_SLEEP_TIMER
        putExtra(EXTRA_SLEEP_MIN, minutes)
        putExtra(EXTRA_SLEEP_END_TRACK, stopAtEnd)
      })
    }

    private fun startSafe(context: Context, intent: Intent) {
      try {
        context.startForegroundService(intent)
      } catch (_: Exception) {
        runCatching { context.startService(intent) }
      }
    }
  }

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val mainHandler = Handler(Looper.getMainLooper())
  private var exoPlayer: ExoPlayer? = null
  private var mediaSession: MediaSession? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var audioFocusRequest: AudioFocusRequest? = null

  private val effectsRack = AudioEffectsRack()
  private lateinit var pcmProcessor: HackyPcmDspProcessor

  private var loadGen = 0
  private var currentArtBitmap: Bitmap? = null
  private var currentTrackStartedElapsedMs = 0L
  private var currentTrackLoggedHistory = false
  private var sleepDeadlineElapsedMs = 0L
  private var sleepStopAtTrackEnd = false
  private var crossfadeTriggeredForGen = -1
  private var pausedByTransientFocusLoss = false
  private var pendingResumeSeekMs = 0L
  private var noisyReceiverRegistered = false

  private val becomingNoisyReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
        pausedByTransientFocusLoss = false
        pausePlayback()
      }
    }
  }

  private val progressTicker = object : Runnable {
    override fun run() {
      val player = exoPlayer ?: return
      val playing = runCatching { player.isPlaying }.getOrDefault(false)
      val pos = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
      val rawDur = runCatching { player.duration }.getOrDefault(C.TIME_UNSET)
      val dur = if (rawDur > 0L && rawDur != C.TIME_UNSET) rawDur else MusicPlayerController.state.value.durationMs

      // Sleep timer countdown + gentle 4s fade-out
      var sleepRem = 0L
      if (sleepDeadlineElapsedMs > 0L) {
        sleepRem = (sleepDeadlineElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        if (sleepRem == 0L) {
          sleepDeadlineElapsedMs = 0L
          player.volume = 1.0f
          pausePlayback()
        } else if (sleepRem < 4000L) {
          player.volume = (sleepRem / 4000f).coerceIn(0.05f, 1f)
        }
      }

      // Crossfade lead-out when enabled
      val cfSec = MusicPlayerController.state.value.dsp.crossfadeSeconds
      if (playing && cfSec > 0 && dur > 15_000L && pos > 5_000L && crossfadeTriggeredForGen != loadGen) {
        val remMs = dur - pos
        val cfMs = cfSec * 1000L
        if (remMs in 1..cfMs) {
          player.volume = (remMs.toFloat() / cfMs.toFloat()).coerceIn(0.08f, 1f)
          if (remMs <= 650L) {
            crossfadeTriggeredForGen = loadGen
            skipRelative(1, fromAutoEnd = true)
          }
        }
      }

      // Log play history for Wrapped once > 18s listened
      if (playing && !currentTrackLoggedHistory && currentTrackStartedElapsedMs > 0L && pos >= 18_000L) {
        val tr = MusicPlayerController.state.value.currentTrack
        if (tr != null) {
          currentTrackLoggedHistory = true
          serviceScope.launch(Dispatchers.IO) {
            HackyMusicDb.get(applicationContext).recordPlay(tr, dur.coerceAtLeast(30_000L))
            tr.youtubeId?.let { YtMusicClient.reportPlaybackToYtMusic(it) }
          }
        }
      }

      MusicPlayerController.updateState {
        it.copy(
          isPlaying = playing,
          positionMs = pos,
          durationMs = dur,
          sleepTimerRemainingMs = sleepRem,
          sleepStopAtTrackEnd = sleepStopAtTrackEnd
        )
      }
      updateMediaSessionState(playing, pos, buffering = player.playbackState == Player.STATE_BUFFERING && !playing)
      if (playing || sleepDeadlineElapsedMs > 0L) {
        mainHandler.postDelayed(this, 650L)
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    MusicPlayerController.init(applicationContext)
    ensureChannel()
    pcmProcessor = HackyPcmDspProcessor { levels ->
      MusicPlayerController.updateState { it.copy(visualizerLevels = levels) }
    }
    initMediaSession()
    try {
      val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        registerReceiver(becomingNoisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
      } else {
        @Suppress("DEPRECATION")
        registerReceiver(becomingNoisyReceiver, filter)
      }
      noisyReceiverRegistered = true
    } catch (_: Exception) {}
    startFg(buildNotification(isPlaying = false))
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    ensureChannel()
    when (intent?.action) {
      ACTION_PLAY_INDEX -> {
        val idx = intent.getIntExtra(EXTRA_INDEX, MusicPlayerController.state.value.currentIndex)
        playAtIndex(idx)
      }
      ACTION_TOGGLE -> {
        val p = exoPlayer
        if (p != null && runCatching { p.isPlaying }.getOrDefault(false)) pausePlayback()
        else resumePlayback()
      }
      ACTION_NEXT -> skipRelative(1, fromAutoEnd = false)
      ACTION_PREV -> skipRelative(-1, fromAutoEnd = false)
      ACTION_SEEK -> {
        val pos = intent.getLongExtra(EXTRA_SEEK_MS, 0L)
        seekPlayer(pos)
      }
      ACTION_APPLY_DSP -> applyCurrentDsp()
      ACTION_SLEEP_TIMER -> {
        val min = intent.getIntExtra(EXTRA_SLEEP_MIN, 0)
        val atEnd = intent.getBooleanExtra(EXTRA_SLEEP_END_TRACK, false)
        sleepStopAtTrackEnd = atEnd
        sleepDeadlineElapsedMs = if (!atEnd && min > 0) SystemClock.elapsedRealtime() + min * 60_000L else 0L
        if (min == 0 && !atEnd) exoPlayer?.volume = 1.0f
        MusicPlayerController.updateState {
          it.copy(
            sleepTimerRemainingMs = if (sleepDeadlineElapsedMs > 0L) min * 60_000L else 0L,
            sleepStopAtTrackEnd = atEnd
          )
        }
        mainHandler.removeCallbacks(progressTicker)
        mainHandler.post(progressTicker)
      }
      ACTION_STOP -> stopServiceCompletely()
    }
    return START_NOT_STICKY
  }

  private fun playAtIndex(index: Int) {
    val st = MusicPlayerController.state.value
    val q = st.queue
    if (index !in q.indices) return
    val track = HackyMusicDb.get(this).enrichTrack(q[index])
    val gen = ++loadGen
    currentTrackLoggedHistory = false
    currentTrackStartedElapsedMs = SystemClock.elapsedRealtime()
    currentArtBitmap = null

    MusicPlayerController.updateState {
      it.copy(
        currentIndex = index,
        currentTrack = track,
        isLoading = true,
        isPlaying = false,
        positionMs = 0L,
        durationMs = track.durationMs,
        errorMessage = null
      )
    }
    updateMediaMetadata(track, track.durationMs)
    updateMediaSessionState(false, 0L, buffering = true)
    startFg(buildNotification(isPlaying = true))

    // Load artwork asynchronously for notification + lockscreen
    serviceScope.launch {
      val bmp = MusicPlayerController.loadArtworkBitmap(applicationContext, track.bestArtworkUrl)
      if (gen == loadGen && bmp != null) {
        currentArtBitmap = bmp
        updateMediaMetadata(track, MusicPlayerController.state.value.durationMs)
        refreshNotification(MusicPlayerController.state.value.isPlaying)
      }
    }

    // Auto-populate Up Next radio queue if single YT Music track
    if (q.size <= 1 && track.youtubeId != null) {
      serviceScope.launch {
        val related = YtMusicClient.fetchUpNextQueue(track.youtubeId!!, track.playlistId)
        if (gen == loadGen && related.isNotEmpty()) {
          val filtered = related.filter { it.id != track.id }
          if (filtered.isNotEmpty()) {
            val db = HackyMusicDb.get(applicationContext)
            MusicPlayerController.updateState { cur ->
              if (cur.currentTrack?.id == track.id && cur.queue.size <= 1) {
                cur.copy(queue = listOf(track) + filtered.map { db.enrichTrack(it) }, currentIndex = 0)
              } else cur
            }
          }
        }
      }
    }

    // Check offline vault or local file first -> zero network needed!
    val offlinePath = track.offlineFilePath
    if (!offlinePath.isNullOrBlank() && File(offlinePath).exists()) {
      startExoWithLocalUri(Uri.fromFile(File(offlinePath)), gen, track)
      return
    }
    if (track.isLocal && !track.localUri.isNullOrBlank()) {
      startExoWithLocalUri(Uri.parse(track.localUri), gen, track)
      return
    }

    val vid = track.youtubeId
    if (vid == null) {
      MusicPlayerController.updateState { it.copy(isLoading = false, errorMessage = "Unsupported audio source") }
      return
    }

    serviceScope.launch {
      val candidates = YtMusicClient.resolveAudioStreams(vid)
      if (gen != loadGen) return@launch
      if (candidates.isEmpty()) {
        MusicPlayerController.updateState {
          it.copy(isLoading = false, isPlaying = false, errorMessage = "Could not resolve audio stream")
        }
        updateMediaSessionState(false, 0L)
        refreshNotification(false)
        return@launch
      }
      startExoWithCandidates(candidates, 0, gen, track)
    }
  }

  private fun buildExoPlayer(dataSourceFactory: DataSource.Factory): ExoPlayer {
    releaseExoPlayer()
    val renderersFactory = object : DefaultRenderersFactory(this) {
      override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
      ): AudioSink {
        return DefaultAudioSink.Builder(context)
          .setAudioProcessors(arrayOf<AudioProcessor>(pcmProcessor))
          .build()
      }
    }
    return ExoPlayer.Builder(this, renderersFactory)
      .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
      .build()
  }

  private fun startExoWithLocalUri(uri: Uri, gen: Int, track: MusicTrack) {
    try {
      val dsFactory = DefaultDataSource.Factory(this)
      val player = buildExoPlayer(dsFactory)
      attachPlayerListeners(player, gen, track, null, 0)
      exoPlayer = player
      requestAudioFocus()
      applyCurrentDsp()
      player.setMediaItem(MediaItem.fromUri(uri))
      player.playWhenReady = true
      player.prepare()
    } catch (e: Exception) {
      Log.e("HackyMusic", "Local ExoPlayer error", e)
      MusicPlayerController.updateState { it.copy(isLoading = false, errorMessage = e.message ?: "Local play failed") }
    }
  }

  private fun startExoWithCandidates(
    candidates: List<ResolvedStreamCandidate>,
    idx: Int,
    gen: Int,
    track: MusicTrack
  ) {
    if (gen != loadGen || idx !in candidates.indices) return
    val cand = candidates[idx]
    try {
      val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(cand.userAgent)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(10_000)
        .setReadTimeoutMs(12_000)
      val smartFactory = DataSource.Factory { SmartRangeHttpDataSource(httpFactory.createDataSource()) }
      val player = buildExoPlayer(smartFactory)
      attachPlayerListeners(player, gen, track, candidates, idx)
      exoPlayer = player
      requestAudioFocus()
      applyCurrentDsp()
      player.setMediaItem(MediaItem.fromUri(cand.url))
      player.playWhenReady = true
      player.prepare()
    } catch (e: Exception) {
      if (idx + 1 < candidates.size) {
        startExoWithCandidates(candidates, idx + 1, gen, track)
      } else {
        MusicPlayerController.updateState { it.copy(isLoading = false, errorMessage = e.message ?: "Stream error") }
      }
    }
  }

  private fun attachPlayerListeners(
    player: ExoPlayer,
    gen: Int,
    track: MusicTrack,
    candidates: List<ResolvedStreamCandidate>?,
    candIdx: Int
  ) {
    player.addListener(object : Player.Listener {
      override fun onAudioSessionIdChanged(audioSessionId: Int) {
        if (gen != loadGen) return
        effectsRack.attachToSession(audioSessionId, MusicPlayerController.state.value.dsp)
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (gen != loadGen) return
        if (playbackState == Player.STATE_READY) {
          effectsRack.attachToSession(player.audioSessionId, MusicPlayerController.state.value.dsp)
          val dur = player.duration.let { if (it > 0L && it != C.TIME_UNSET) it else track.durationMs }
          if (pendingResumeSeekMs > 2000L && (dur <= 0L || pendingResumeSeekMs < dur - 2000L)) {
            val seekTarget = pendingResumeSeekMs
            pendingResumeSeekMs = 0L
            player.seekTo(seekTarget)
          } else {
            pendingResumeSeekMs = 0L
          }
          if (dur > 0L) {
            MusicPlayerController.updateState { it.copy(durationMs = dur, isLoading = false) }
            updateMediaMetadata(track, dur)
          }
        } else if (playbackState == Player.STATE_ENDED) {
          if (sleepStopAtTrackEnd) {
            sleepStopAtTrackEnd = false
            MusicPlayerController.updateState { it.copy(isPlaying = false, sleepStopAtTrackEnd = false) }
            pausePlayback()
            return
          }
          val rep = MusicPlayerController.state.value.repeatMode
          if (rep == RepeatMode.ONE) {
            player.seekTo(0L)
            player.play()
          } else {
            skipRelative(1, fromAutoEnd = true)
          }
        }
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (gen != loadGen) return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.let { if (it > 0L && it != C.TIME_UNSET) it else MusicPlayerController.state.value.durationMs }
        if (isPlaying) {
          acquireWakeLock()
          player.volume = 1.0f
          mainHandler.removeCallbacks(progressTicker)
          mainHandler.post(progressTicker)
        } else {
          if (sleepDeadlineElapsedMs == 0L) mainHandler.removeCallbacks(progressTicker)
          releaseWakeLock()
        }
        MusicPlayerController.updateState {
          it.copy(isLoading = false, isPlaying = isPlaying, positionMs = pos, durationMs = dur, errorMessage = null)
        }
        updateMediaSessionState(isPlaying, pos)
        if (isPlaying) {
          startFg(buildNotification(true))
        } else {
          runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
          refreshNotification(false)
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        if (gen != loadGen) return
        Log.w("HackyMusic", "Playback error cand=$candIdx code=${error.errorCodeName}", error)
        if (candidates != null && candIdx + 1 < candidates.size) {
          startExoWithCandidates(candidates, candIdx + 1, gen, track)
          return
        }
        mainHandler.removeCallbacks(progressTicker)
        releaseWakeLock()
        MusicPlayerController.updateState {
          it.copy(isLoading = false, isPlaying = false, errorMessage = "Playback failed (${error.errorCodeName})")
        }
        updateMediaSessionState(false, 0L)
        refreshNotification(false)
      }
    })
  }

  private fun applyCurrentDsp() {
    val dsp = MusicPlayerController.state.value.dsp
    pcmProcessor.audio8dEnabled = dsp.audio8dEnabled
    pcmProcessor.visualizerEnabled = dsp.visualizerEnabled
    exoPlayer?.let { p ->
      runCatching {
        p.playbackParameters = PlaybackParameters(dsp.speed.coerceIn(0.5f, 1.75f), dsp.pitch.coerceIn(0.6f, 1.5f))
      }
      effectsRack.attachToSession(p.audioSessionId, dsp)
    }
  }

  private fun resumePlayback() {
    pausedByTransientFocusLoss = false
    val p = exoPlayer
    val st = MusicPlayerController.state.value
    val needsReload = p == null ||
      p.playbackState == Player.STATE_IDLE ||
      p.playerError != null ||
      st.errorMessage != null
    if (needsReload) {
      val idx = st.currentIndex
      if (idx >= 0) {
        pendingResumeSeekMs = st.positionMs
        playAtIndex(idx)
      }
      return
    }
    requestAudioFocus()
    p.volume = 1.0f
    p.play()
    acquireWakeLock()
    startFg(buildNotification(true))
    mainHandler.removeCallbacks(progressTicker)
    mainHandler.post(progressTicker)
  }

  private fun pausePlayback(fromTransientFocusLoss: Boolean = false) {
    if (!fromTransientFocusLoss) pausedByTransientFocusLoss = false
    val p = exoPlayer ?: return
    p.pause()
    releaseWakeLock()
    val pos = p.currentPosition.coerceAtLeast(0L)
    MusicPlayerController.updateState { it.copy(isPlaying = false, positionMs = pos) }
    updateMediaSessionState(false, pos)
    runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
    refreshNotification(false)
  }

  private fun seekPlayer(posMs: Long) {
    val p = exoPlayer ?: return
    val dur = MusicPlayerController.state.value.durationMs
    val clamped = if (dur > 0L) posMs.coerceIn(0L, dur) else posMs.coerceAtLeast(0L)
    p.seekTo(clamped)
    val playing = runCatching { p.isPlaying }.getOrDefault(false)
    MusicPlayerController.updateState { it.copy(positionMs = clamped) }
    updateMediaSessionState(playing, clamped)
  }

  private fun skipRelative(delta: Int, fromAutoEnd: Boolean) {
    val st = MusicPlayerController.state.value
    val q = st.queue
    if (q.isEmpty()) return

    if (delta < 0 && (st.positionMs > 3500L || st.currentIndex <= 0)) {
      seekPlayer(0L)
      return
    }

    val nextIdx = if (st.shuffleEnabled && q.size > 1 && delta > 0) {
      var pick = Random.nextInt(q.size)
      if (pick == st.currentIndex) pick = (pick + 1) % q.size
      pick
    } else {
      val raw = st.currentIndex + delta
      when {
        raw in q.indices -> raw
        st.repeatMode == RepeatMode.ALL -> if (raw < 0) q.lastIndex else 0
        fromAutoEnd -> {
          pausePlayback()
          return
        }
        else -> raw.coerceIn(0, q.lastIndex)
      }
    }
    playAtIndex(nextIdx)
  }

  private fun initMediaSession() {
    mediaSession = MediaSession(this, "HackyMusicMediaSession").apply {
      setCallback(object : MediaSession.Callback() {
        override fun onPlay() = resumePlayback()
        override fun onPause() = pausePlayback()
        override fun onSkipToNext() = skipRelative(1, fromAutoEnd = false)
        override fun onSkipToPrevious() = skipRelative(-1, fromAutoEnd = false)
        override fun onSeekTo(pos: Long) = seekPlayer(pos)
        override fun onStop() = stopServiceCompletely()
      })
      isActive = true
    }
  }

  private fun updateMediaMetadata(track: MusicTrack, durationMs: Long) {
    val ms = mediaSession ?: return
    try {
      val b = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
        .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist)
        .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album.ifBlank { "Musica" })
        .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs.coerceAtLeast(0L))
      currentArtBitmap?.let { bmp ->
        if (!bmp.isRecycled) {
          b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
          b.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, bmp)
        }
      }
      ms.setMetadata(b.build())
    } catch (_: Exception) {}
  }

  private fun updateMediaSessionState(isPlaying: Boolean, positionMs: Long, buffering: Boolean = false) {
    val ms = mediaSession ?: return
    try {
      val state = when {
        buffering -> PlaybackState.STATE_BUFFERING
        isPlaying -> PlaybackState.STATE_PLAYING
        else -> PlaybackState.STATE_PAUSED
      }
      val actions = PlaybackState.ACTION_PLAY or
        PlaybackState.ACTION_PAUSE or
        PlaybackState.ACTION_PLAY_PAUSE or
        PlaybackState.ACTION_SKIP_TO_NEXT or
        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
        PlaybackState.ACTION_SEEK_TO or
        PlaybackState.ACTION_STOP
      val speed = if (isPlaying) MusicPlayerController.state.value.dsp.speed else 0f
      ms.setPlaybackState(
        PlaybackState.Builder()
          .setActions(actions)
          .setState(state, positionMs.coerceAtLeast(0L), speed)
          .build()
      )
    } catch (_: Exception) {}
  }

  private fun ensureChannel() {
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (nm.getNotificationChannel(CHANNEL_ID) == null) {
      val ch = NotificationChannel(CHANNEL_ID, "Musica Playback", NotificationManager.IMPORTANCE_LOW).apply {
        setShowBadge(false)
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      }
      nm.createNotificationChannel(ch)
    }
  }

  private fun startFg(notif: Notification) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    } else {
      startForeground(NOTIF_ID, notif)
    }
  }

  private fun refreshNotification(isPlaying: Boolean) {
    runCatching {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      nm.notify(NOTIF_ID, buildNotification(isPlaying))
    }
  }

  private fun buildNotification(isPlaying: Boolean): Notification {
    val track = MusicPlayerController.state.value.currentTrack
    val openPi = PendingIntent.getActivity(
      this, 10,
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val prevPi = PendingIntent.getForegroundService(
      this, 11,
      Intent(this, HackyMusicService::class.java).apply { action = ACTION_PREV },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val togglePi = PendingIntent.getForegroundService(
      this, 12,
      Intent(this, HackyMusicService::class.java).apply { action = ACTION_TOGGLE },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val nextPi = PendingIntent.getForegroundService(
      this, 13,
      Intent(this, HackyMusicService::class.java).apply { action = ACTION_NEXT },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val stopPi = PendingIntent.getForegroundService(
      this, 14,
      Intent(this, HackyMusicService::class.java).apply { action = ACTION_STOP },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val playIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
    val playLabel = if (isPlaying) "Pause" else "Play"

    val builder = Notification.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_music)
      .setContentTitle(track?.title ?: "Musica")
      .setContentText(track?.artist ?: "Ready to play")
      .setContentIntent(openPi)
      .setOngoing(isPlaying)
      .setVisibility(Notification.VISIBILITY_PUBLIC)
      .addAction(Notification.Action.Builder(android.R.drawable.ic_media_previous, "Previous", prevPi).build())
      .addAction(Notification.Action.Builder(playIcon, playLabel, togglePi).build())
      .addAction(Notification.Action.Builder(android.R.drawable.ic_media_next, "Next", nextPi).build())
      .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi).build())

    currentArtBitmap?.let { bmp ->
      if (!bmp.isRecycled) builder.setLargeIcon(bmp)
    }
    mediaSession?.sessionToken?.let { token ->
      builder.style = Notification.MediaStyle()
        .setMediaSession(token)
        .setShowActionsInCompactView(0, 1, 2)
    }
    return builder.build()
  }

  private fun requestAudioFocus() {
    try {
      val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
      if (audioFocusRequest == null) {
        audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .build()
          )
          .setOnAudioFocusChangeListener { change ->
            when (change) {
              AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                pausePlayback()
              }
              AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                val wasPlaying = runCatching { exoPlayer?.isPlaying == true }.getOrDefault(false)
                if (wasPlaying) {
                  pausedByTransientFocusLoss = true
                  pausePlayback(fromTransientFocusLoss = true)
                }
              }
              AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> exoPlayer?.volume = 0.25f
              AudioManager.AUDIOFOCUS_GAIN -> {
                exoPlayer?.volume = 1.0f
                if (pausedByTransientFocusLoss) {
                  pausedByTransientFocusLoss = false
                  resumePlayback()
                }
              }
            }
          }
          .build()
      }
      audioFocusRequest?.let { am.requestAudioFocus(it) }
    } catch (_: Exception) {}
  }

  private fun abandonAudioFocus() {
    runCatching {
      val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
      audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
    }
  }

  private fun acquireWakeLock() {
    try {
      if (wakeLock == null) {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HackyMusic::AudioLock").apply {
          setReferenceCounted(false)
        }
      }
      if (wakeLock?.isHeld == false) wakeLock?.acquire(60 * 60 * 1000L)
    } catch (_: Exception) {}
  }

  private fun releaseWakeLock() {
    runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
  }

  private fun releaseExoPlayer() {
    mainHandler.removeCallbacks(progressTicker)
    effectsRack.release()
    runCatching { exoPlayer?.stop() }
    runCatching { exoPlayer?.release() }
    exoPlayer = null
  }

  private fun stopServiceCompletely() {
    releaseExoPlayer()
    abandonAudioFocus()
    releaseWakeLock()
    MusicPlayerController.updateState {
      it.copy(isPlaying = false, isLoading = false, sleepTimerRemainingMs = 0L, sleepStopAtTrackEnd = false)
    }
    runCatching { mediaSession?.isActive = false }
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    if (noisyReceiverRegistered) {
      runCatching { unregisterReceiver(becomingNoisyReceiver) }
      noisyReceiverRegistered = false
    }
    releaseExoPlayer()
    abandonAudioFocus()
    releaseWakeLock()
    runCatching { mediaSession?.release() }
    serviceScope.cancel()
    super.onDestroy()
  }

  /**
   * Transparently switches to 512KB bounded Range requests if YouTube CDN returns 403 on open-ended GET.
   */
  private class SmartRangeHttpDataSource(
    private val inner: HttpDataSource
  ) : DataSource {
    companion object {
      private const val CHUNK_BYTES = 512L * 1024L
    }

    private var baseSpec: DataSpec? = null
    private var chunked = false
    private var totalSize = C.LENGTH_UNSET.toLong()
    private var currentPos = 0L
    private var remainingInChunk = 0L

    override fun addTransferListener(transferListener: TransferListener) = inner.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
      baseSpec = dataSpec
      chunked = false
      totalSize = C.LENGTH_UNSET.toLong()
      currentPos = dataSpec.position
      remainingInChunk = 0L

      return try {
        inner.open(dataSpec)
      } catch (e: HttpDataSource.InvalidResponseCodeException) {
        if (e.responseCode == 403 && dataSpec.length == C.LENGTH_UNSET.toLong()) {
          runCatching { inner.close() }
          chunked = true
          openNextChunk(dataSpec)
        } else throw e
      }
    }

    private fun openNextChunk(spec: DataSpec): Long {
      val endExclusive = if (totalSize > 0L) minOf(currentPos + CHUNK_BYTES, totalSize) else currentPos + CHUNK_BYTES
      val chunkLen = (endExclusive - currentPos).coerceAtLeast(1L)
      val chunkSpec = spec.buildUpon().setPosition(currentPos).setLength(chunkLen).build()
      val opened = inner.open(chunkSpec)
      if (totalSize <= 0L) {
        val cr = inner.responseHeaders["Content-Range"]?.firstOrNull()
          ?: inner.responseHeaders["content-range"]?.firstOrNull()
        cr?.substringAfter('/')?.toLongOrNull()?.takeIf { it > 0L }?.let { totalSize = it }
      }
      remainingInChunk = if (opened > 0L) opened else chunkLen
      return if (totalSize > 0L) (totalSize - currentPos).coerceAtLeast(0L) else C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
      if (length == 0) return 0
      if (!chunked) return inner.read(buffer, offset, length)
      if (totalSize in 1..currentPos) return C.RESULT_END_OF_INPUT
      if (remainingInChunk <= 0L) {
        runCatching { inner.close() }
        val spec = baseSpec ?: return C.RESULT_END_OF_INPUT
        openNextChunk(spec)
        if (remainingInChunk <= 0L) return C.RESULT_END_OF_INPUT
      }
      val toRead = minOf(length.toLong(), remainingInChunk).toInt()
      val readBytes = inner.read(buffer, offset, toRead)
      if (readBytes == C.RESULT_END_OF_INPUT) {
        remainingInChunk = 0L
        if (totalSize in 1..currentPos) return C.RESULT_END_OF_INPUT
        val spec = baseSpec ?: return C.RESULT_END_OF_INPUT
        runCatching { inner.close() }
        openNextChunk(spec)
        if (remainingInChunk <= 0L) return C.RESULT_END_OF_INPUT
        return inner.read(buffer, offset, minOf(length.toLong(), remainingInChunk).toInt()).also { r ->
          if (r > 0) {
            currentPos += r
            remainingInChunk -= r
          }
        }
      }
      if (readBytes > 0) {
        currentPos += readBytes
        remainingInChunk -= readBytes
      }
      return readBytes
    }

    override fun getUri(): Uri? = inner.uri
    override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders
    override fun close() {
      baseSpec = null
      chunked = false
      remainingInChunk = 0L
      inner.close()
    }
  }
}
