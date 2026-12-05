package com.hackymax.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hackymax.music.audio.MusicPlayerController
import com.hackymax.music.model.DspPreset
import com.hackymax.music.model.LyricsResult
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.PlayerUiState
import com.hackymax.music.model.RepeatMode
import com.hackymax.music.model.TrackSource
import com.hackymax.music.network.LyricsClient
import kotlinx.coroutines.launch

private enum class NowPlayingPanel { NONE, LYRICS, UP_NEXT, EFFECTS, SLEEP }

@Composable
fun NowPlayingScreen(
  state: PlayerUiState,
  downloadProgress: Map<String, Float>,
  onClose: () -> Unit,
  onDownloadTrack: (MusicTrack) -> Unit,
  onToggleFavorite: () -> Unit
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val track = state.currentTrack ?: return

  var palette by remember(track.id) { mutableStateOf(DynamicArtPalette()) }
  val animPrimary by animateColorAsState(palette.primary, tween(650), label = "bgPrimary")
  val animAccent by animateColorAsState(palette.accent, tween(650), label = "bgAccent")

  var activePanel by remember { mutableStateOf(NowPlayingPanel.NONE) }
  var lyricsResult by remember(track.id) { mutableStateOf<LyricsResult?>(null) }
  var isLoadingLyrics by remember(track.id) { mutableStateOf(false) }
  var showTranslation by remember(track.id) { mutableStateOf(false) }
  var isTranslating by remember(track.id) { mutableStateOf(false) }

  LaunchedEffect(track.id, activePanel) {
    if (activePanel == NowPlayingPanel.LYRICS && lyricsResult == null && !isLoadingLyrics) {
      isLoadingLyrics = true
      lyricsResult = LyricsClient.fetchLyrics(context, track)
      isLoadingLyrics = false
    }
  }

  var isDraggingSeek by remember { mutableStateOf(false) }
  var dragFrac by remember { mutableFloatStateOf(0f) }
  val durMs = state.durationMs.coerceAtLeast(0L)
  val posMs = if (isDraggingSeek && durMs > 0L) (dragFrac * durMs).toLong() else state.positionMs
  val seekFrac = if (isDraggingSeek) dragFrac else if (durMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(HackyColors.Bg)
      .background(
        Brush.verticalGradient(
          colors = listOf(
            animPrimary.copy(alpha = 0.88f),
            Color(0xFF10121B),
            HackyColors.Bg
          )
        )
      )
      .clickable(enabled = true, onClick = {})
      .statusBarsPadding()
      .navigationBarsPadding()
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 22.dp)
    ) {
      // Top Bar: Down arrow, "Now playing" + Source badge, Offline Download button
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable { onClose() },
          contentAlignment = Alignment.Center
        ) {
          ChevronDownGlyph(color = Color.White, modifier = Modifier.size(22.dp))
        }
        Column(
          modifier = Modifier.weight(1f),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          Text("Now playing", color = Color(0xFFD5DAE8), fontSize = 12.sp, fontWeight = FontWeight.Medium)
          val sourceTag = when {
            track.isOfflineDownloaded -> "Offline Vault"
            track.source == TrackSource.LOCAL -> "On Phone"
            track.source == TrackSource.SPOTIFY_MATCHED -> "Spotify • Studio Audio"
            else -> "YouTube Music"
          }
          Text(sourceTag, color = animAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        if (!track.isLocal) {
          val dlPct = downloadProgress[track.id]
          Box(
            modifier = Modifier
              .size(38.dp)
              .clip(CircleShape)
              .background(Color.White.copy(alpha = 0.08f))
              .clickable { onDownloadTrack(track) },
            contentAlignment = Alignment.Center
          ) {
            if (dlPct != null) {
              CircularProgressIndicator(
                progress = { dlPct },
                color = animAccent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
              )
            } else {
              DownloadGlyph(
                done = track.isOfflineDownloaded,
                color = if (track.isOfflineDownloaded) HackyColors.SpotifyGreen else Color.White,
                modifier = Modifier.size(19.dp)
              )
            }
          }
        } else {
          Spacer(Modifier.size(38.dp))
        }
      }

      // Main Center Area: Either Living Album Artwork (+ Audio-Reactive Visualizer) OR Active Sub-Panel
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f),
        contentAlignment = Alignment.Center
      ) {
        when (activePanel) {
          NowPlayingPanel.NONE -> {
            Column(
              modifier = Modifier.fillMaxWidth(),
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              var swipeAccum = 0f
              Box(
                modifier = Modifier
                  .fillMaxWidth(0.92f)
                  .aspectRatio(1f)
                  .clip(RoundedCornerShape(22.dp))
                  .pointerInput(track.id) {
                    detectHorizontalDragGestures(
                      onDragStart = { swipeAccum = 0f },
                      onHorizontalDrag = { _, dragAmount -> swipeAccum += dragAmount },
                      onDragEnd = {
                        if (swipeAccum < -120f) MusicPlayerController.skipNext(context)
                        else if (swipeAccum > 120f) MusicPlayerController.skipPrev(context)
                      }
                    )
                  }
              ) {
                ArtworkBox(
                  artworkUrl = track.bestArtworkUrl,
                  cornerRadius = 22.dp,
                  modifier = Modifier.fillMaxSize(),
                  onBitmapLoaded = { bmp -> palette = extractPaletteFromBitmap(bmp) }
                )
                // Audio-Reactive 24-Bar Visualizer overlay at bottom of artwork
                if (state.dsp.visualizerEnabled) {
                  Box(
                    modifier = Modifier
                      .align(Alignment.BottomCenter)
                      .fillMaxWidth()
                      .height(54.dp)
                      .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)))
                      )
                      .padding(horizontal = 16.dp, vertical = 10.dp)
                  ) {
                    AudioVisualizerBars(
                      levels = state.visualizerLevels,
                      barColor = animAccent,
                      modifier = Modifier.fillMaxSize()
                    )
                  }
                }
              }
            }
          }
          NowPlayingPanel.LYRICS -> {
            LyricsPanel(
              result = lyricsResult,
              isLoading = isLoadingLyrics,
              positionMs = state.positionMs,
              accent = animAccent,
              showTranslation = showTranslation,
              isTranslating = isTranslating,
              onToggleTranslation = {
                val cur = lyricsResult ?: return@LyricsPanel
                if (!showTranslation && cur.syncedLines.isNotEmpty() && cur.syncedLines.none { it.translation != null }) {
                  isTranslating = true
                  scope.launch {
                    val tr = LyricsClient.translateLines(cur.syncedLines, "en")
                    lyricsResult = cur.copy(syncedLines = tr)
                    showTranslation = true
                    isTranslating = false
                  }
                } else {
                  showTranslation = !showTranslation
                }
              },
              onSeekLine = { ms -> MusicPlayerController.seekTo(context, ms) }
            )
          }
          NowPlayingPanel.UP_NEXT -> {
            UpNextPanel(
              queue = state.queue,
              currentIndex = state.currentIndex,
              onJump = { idx -> MusicPlayerController.jumpToIndex(context, idx) },
              onRemove = { idx -> MusicPlayerController.removeFromQueue(idx) }
            )
          }
          NowPlayingPanel.EFFECTS -> {
            ProEffectsPanel(
              state = state,
              accent = animAccent,
              onSelectPreset = { p -> MusicPlayerController.applyDspPreset(context, p) },
              onUpdateDsp = { transform -> MusicPlayerController.updateDsp(context, transform) }
            )
          }
          NowPlayingPanel.SLEEP -> {
            SleepTimerPanel(
              remainingMs = state.sleepTimerRemainingMs,
              stopAtEnd = state.sleepStopAtTrackEnd,
              accent = animAccent,
              onSetMinutes = { m -> MusicPlayerController.setSleepTimer(context, m, false) },
              onSetEndOfTrack = { MusicPlayerController.setSleepTimer(context, 0, true) },
              onCancel = { MusicPlayerController.cancelSleepTimer(context) }
            )
          }
        }
      }

      Spacer(Modifier.height(10.dp))

      // Track Title, Artist & Favorite Heart
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = track.title,
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = state.errorMessage ?: track.artist,
            color = if (state.errorMessage != null) Color(0xFFFF6E6E) else Color(0xFFB5BCD0),
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        Spacer(Modifier.width(10.dp))
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable { onToggleFavorite() },
          contentAlignment = Alignment.Center
        ) {
          HeartGlyph(
            filled = track.isFavorite,
            color = if (track.isFavorite) animAccent else Color(0xFFB5BCD0),
            modifier = Modifier.size(23.dp)
          )
        }
      }

      Spacer(Modifier.height(10.dp))

      // Slim Responsive Custom Seekbar
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(26.dp)
          .pointerInput(durMs) {
            detectTapGestures { off ->
              if (durMs > 0L && size.width > 0) {
                val f = (off.x / size.width.toFloat()).coerceIn(0f, 1f)
                MusicPlayerController.seekTo(context, (f * durMs).toLong())
              }
            }
          }
          .pointerInput(durMs) {
            detectHorizontalDragGestures(
              onDragStart = { off ->
                if (size.width > 0) {
                  isDraggingSeek = true
                  dragFrac = (off.x / size.width.toFloat()).coerceIn(0f, 1f)
                }
              },
              onDragEnd = {
                if (durMs > 0L) MusicPlayerController.seekTo(context, (dragFrac * durMs).toLong())
                isDraggingSeek = false
              },
              onDragCancel = { isDraggingSeek = false },
              onHorizontalDrag = { change, _ ->
                change.consume()
                if (size.width > 0) {
                  isDraggingSeek = true
                  dragFrac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                }
              }
            )
          }
      ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
          val w = size.width
          val cy = size.height / 2f
          val trackH = 3.5.dp.toPx()
          val r = if (isDraggingSeek) 7.dp.toPx() else 5.dp.toPx()
          val sx = r
          val ex = (w - r).coerceAtLeast(sx + 1f)
          val tw = ex - sx
          val fw = tw * seekFrac
          drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(sx, cy - trackH / 2f), Size(tw, trackH), CornerRadius(trackH))
          if (fw > 0f) {
            drawRoundRect(Color.White, Offset(sx, cy - trackH / 2f), Size(fw, trackH), CornerRadius(trackH))
          }
          drawCircle(Color.White, radius = r, center = Offset(sx + fw, cy))
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(formatTimeMs(posMs), color = Color(0xFF9EA4B8), fontSize = 11.sp)
        Text(formatTimeMs(durMs), color = Color(0xFF9EA4B8), fontSize = 11.sp)
      }

      Spacer(Modifier.height(10.dp))

      // Transport Controls: Shuffle | Prev | Rounded Pill Play/Pause | Next | Repeat
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable { MusicPlayerController.toggleShuffle() },
          contentAlignment = Alignment.Center
        ) {
          ShuffleGlyph(
            color = if (state.shuffleEnabled) animAccent else Color(0xFF8C93A8),
            modifier = Modifier.size(20.dp)
          )
        }

        Box(
          modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable { MusicPlayerController.skipPrev(context) },
          contentAlignment = Alignment.Center
        ) {
          PrevGlyph(color = Color.White, modifier = Modifier.size(22.dp))
        }

        Box(
          modifier = Modifier
            .width(84.dp)
            .height(58.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .clickable { MusicPlayerController.togglePlayPause(context) },
          contentAlignment = Alignment.Center
        ) {
          if (state.isLoading) {
            CircularProgressIndicator(color = Color(0xFF0A0B10), strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
          } else if (state.isPlaying) {
            PauseGlyph(color = Color(0xFF0A0B10), modifier = Modifier.size(24.dp))
          } else {
            PlayGlyph(color = Color(0xFF0A0B10), modifier = Modifier.size(24.dp))
          }
        }

        Box(
          modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable { MusicPlayerController.skipNext(context) },
          contentAlignment = Alignment.Center
        ) {
          NextGlyph(color = Color.White, modifier = Modifier.size(22.dp))
        }

        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable { MusicPlayerController.cycleRepeat() },
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RepeatGlyph(
              color = if (state.repeatMode != RepeatMode.OFF) animAccent else Color(0xFF8C93A8),
              modifier = Modifier.size(20.dp)
            )
            if (state.repeatMode == RepeatMode.ONE) {
              Text("1", color = animAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
          }
        }
      }

      Spacer(Modifier.height(16.dp))

      // Bottom Frosted Feature Pills: Lyrics | Up next | Effects | Sleep
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        NowPlayingPill("Lyrics", activePanel == NowPlayingPanel.LYRICS, animAccent) {
          activePanel = if (activePanel == NowPlayingPanel.LYRICS) NowPlayingPanel.NONE else NowPlayingPanel.LYRICS
        }
        NowPlayingPill("Up next (${state.queue.size})", activePanel == NowPlayingPanel.UP_NEXT, animAccent) {
          activePanel = if (activePanel == NowPlayingPanel.UP_NEXT) NowPlayingPanel.NONE else NowPlayingPanel.UP_NEXT
        }
        val dspActive = state.dsp.preset != DspPreset.FLAT || state.dsp.eqEnabled || state.dsp.bassBoostStrength > 0 || state.dsp.reverbPreset > 0 || state.dsp.audio8dEnabled || state.dsp.speed != 1f
        NowPlayingPill(if (dspActive) "Effects • On" else "Effects", activePanel == NowPlayingPanel.EFFECTS, animAccent) {
          activePanel = if (activePanel == NowPlayingPanel.EFFECTS) NowPlayingPanel.NONE else NowPlayingPanel.EFFECTS
        }
        val sleepLabel = when {
          state.sleepStopAtTrackEnd -> "Sleep • End"
          state.sleepTimerRemainingMs > 0L -> "Sleep • ${(state.sleepTimerRemainingMs / 60_000L) + 1}m"
          else -> "Sleep"
        }
        NowPlayingPill(sleepLabel, activePanel == NowPlayingPanel.SLEEP, animAccent) {
          activePanel = if (activePanel == NowPlayingPanel.SLEEP) NowPlayingPanel.NONE else NowPlayingPanel.SLEEP
        }
      }
    }
  }
}

@Composable
private fun NowPlayingPill(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .clip(RoundedCornerShape(999.dp))
      .background(if (selected) accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
      .border(1.dp, if (selected) accent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 9.dp)
  ) {
    Text(
      text = label,
      color = if (selected) Color.White else Color(0xFFD0D5E4),
      fontSize = 12.sp,
      fontWeight = FontWeight.SemiBold
    )
  }
}

@Composable
private fun AudioVisualizerBars(levels: List<Float>, barColor: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val n = levels.size.coerceAtLeast(1)
    val gap = 4.dp.toPx()
    val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(2f)
    for (i in 0 until n) {
      val lvl = levels[i].coerceIn(0.06f, 1f)
      val bh = size.height * lvl
      val x = i * (barW + gap)
      drawRoundRect(
        color = barColor.copy(alpha = 0.45f + 0.5f * lvl),
        topLeft = Offset(x, size.height - bh),
        size = Size(barW, bh),
        cornerRadius = CornerRadius(barW / 2f)
      )
    }
  }
}

@Composable
private fun LyricsPanel(
  result: LyricsResult?,
  isLoading: Boolean,
  positionMs: Long,
  accent: Color,
  showTranslation: Boolean,
  isTranslating: Boolean,
  onToggleTranslation: () -> Unit,
  onSeekLine: (Long) -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(20.dp))
      .background(Color.Black.copy(alpha = 0.42f))
      .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
      .padding(14.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text("Synced Lyrics • LRCLIB", color = Color(0xFFC5CCE0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(999.dp))
          .background(if (showTranslation) accent.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.1f))
          .clickable { onToggleTranslation() }
          .padding(horizontal = 10.dp, vertical = 5.dp)
      ) {
        Text(
          text = if (isTranslating) "Translating..." else if (showTranslation) "Translated" else "Translate",
          color = Color.White,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold
        )
      }
    }
    Spacer(Modifier.height(10.dp))

    if (isLoading) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = accent, strokeWidth = 2.dp)
      }
    } else if (result == null || (result.syncedLines.isEmpty() && result.plainLyrics.isBlank() && !result.isInstrumental)) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("No lyrics found for this track yet.", color = HackyColors.TextSecondary, fontSize = 13.sp)
      }
    } else if (result.isInstrumental) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Instrumental Track", color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
      }
    } else if (result.syncedLines.isNotEmpty()) {
      val activeIdx = remember(positionMs, result.syncedLines) {
        result.syncedLines.indexOfLast { it.timeMs <= positionMs + 250L }.coerceAtLeast(0)
      }
      val listState = rememberLazyListState()
      LaunchedEffect(activeIdx) {
        runCatching { listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0)) }
      }
      LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 12.dp)) {
        itemsIndexed(result.syncedLines) { idx, line ->
          val isCur = idx == activeIdx
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .clickable { onSeekLine(line.timeMs) }
              .padding(vertical = 7.dp, horizontal = 6.dp)
          ) {
            Text(
              text = line.text,
              color = if (isCur) Color.White else Color.White.copy(alpha = 0.42f),
              fontSize = if (isCur) 19.sp else 16.sp,
              fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium
            )
            if (showTranslation && !line.translation.isNullOrBlank()) {
              Text(
                text = line.translation,
                color = if (isCur) accent else accent.copy(alpha = 0.55f),
                fontSize = 13.sp
              )
            }
          }
        }
      }
    } else {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(result.plainLyrics, color = Color(0xFFE5E9F5), fontSize = 15.sp, lineHeight = 22.sp)
      }
    }
  }
}

@Composable
private fun UpNextPanel(
  queue: List<MusicTrack>,
  currentIndex: Int,
  onJump: (Int) -> Unit,
  onRemove: (Int) -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(20.dp))
      .background(Color.Black.copy(alpha = 0.42f))
      .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
  ) {
    Text(
      "Up Next Queue (${queue.size})",
      color = Color(0xFFC5CCE0),
      fontSize = 12.sp,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(14.dp)
    )
    LazyColumn {
      itemsIndexed(queue, key = { i, t -> "q_${i}_${t.id}" }) { idx, tr ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(if (idx == currentIndex) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable { onJump(idx) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          ArtworkBox(artworkUrl = tr.bestArtworkUrl, cornerRadius = 8.dp, modifier = Modifier.size(42.dp))
          Spacer(Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(tr.title, color = if (idx == currentIndex) HackyColors.Accent else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tr.artist, color = HackyColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          if (idx != currentIndex) {
            Box(
              modifier = Modifier
                .size(28.dp)
                .clickable { onRemove(idx) },
              contentAlignment = Alignment.Center
            ) {
              CloseGlyph(color = HackyColors.TextSecondary, modifier = Modifier.size(13.dp))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ProEffectsPanel(
  state: PlayerUiState,
  accent: Color,
  onSelectPreset: (DspPreset) -> Unit,
  onUpdateDsp: ((com.hackymax.music.model.DspSettings) -> com.hackymax.music.model.DspSettings) -> Unit
) {
  val dsp = state.dsp
  val bandLabels = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
  Column(
    modifier = Modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(20.dp))
      .background(Color.Black.copy(alpha = 0.48f))
      .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
      .verticalScroll(rememberScrollState())
      .padding(14.dp)
  ) {
    Text("Pro Sound Effects & DSP", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))

    // One-Tap DSP Presets (Slowed + Reverb, Nightcore, Bass Boost, 8D, etc.)
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      DspPreset.entries.forEach { preset ->
        val active = dsp.preset == preset
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) accent else Color.White.copy(alpha = 0.1f))
            .clickable { onSelectPreset(preset) }
            .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
          Text(
            preset.label,
            color = if (active) Color(0xFF0A0B10) else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }

    Spacer(Modifier.height(14.dp))

    // Independent Speed & Pitch
    DspSliderRow("Speed", "${String.format("%.2f", dsp.speed)}x", dsp.speed, 0.55f..1.65f, accent) { v ->
      onUpdateDsp { it.copy(speed = v) }
    }
    DspSliderRow("Pitch", "${String.format("%.2f", dsp.pitch)}x", dsp.pitch, 0.65f..1.45f, accent) { v ->
      onUpdateDsp { it.copy(pitch = v) }
    }
    DspSliderRow("Bass Boost", "${dsp.bassBoostStrength / 10}%", dsp.bassBoostStrength.toFloat(), 0f..1000f, accent) { v ->
      onUpdateDsp { it.copy(bassBoostStrength = v.toInt()) }
    }
    DspSliderRow("Crossfade", if (dsp.crossfadeSeconds == 0) "Off" else "${dsp.crossfadeSeconds}s", dsp.crossfadeSeconds.toFloat(), 0f..12f, accent) { v ->
      onUpdateDsp { it.copy(crossfadeSeconds = v.toInt()) }
    }

    // Reverb Room Selector
    Text("Reverb Room", color = Color(0xFFC5CCE0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf("Off", "Room", "Hall", "Cathedral").forEachIndexed { idx, name ->
        val sel = dsp.reverbPreset == idx
        Box(
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (sel) accent else Color.White.copy(alpha = 0.08f))
            .clickable { onUpdateDsp { it.copy(reverbPreset = idx) } }
            .padding(vertical = 7.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(name, color = if (sel) Color(0xFF0A0B10) else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    }

    Spacer(Modifier.height(10.dp))

    // Feature Toggles
    DspToggleRow("10-Band Equalizer", dsp.eqEnabled, accent) { on -> onUpdateDsp { it.copy(eqEnabled = on) } }
    if (dsp.eqEnabled) {
      Column(modifier = Modifier.padding(vertical = 4.dp)) {
        bandLabels.forEachIndexed { idx, hz ->
          val gain = dsp.eqBandsDb.getOrElse(idx) { 0f }
          DspSliderRow("$hz Hz", "${if (gain >= 0) "+" else ""}${String.format("%.1f", gain)} dB", gain, -10f..10f, accent) { v ->
            onUpdateDsp { cur ->
              val next = cur.eqBandsDb.toMutableList()
              while (next.size < 10) next.add(0f)
              next[idx] = v
              cur.copy(eqBandsDb = next)
            }
          }
        }
      }
    }
    DspToggleRow("8D Surround Audio", dsp.audio8dEnabled, accent) { on -> onUpdateDsp { it.copy(audio8dEnabled = on) } }
    DspToggleRow("Volume Normalization", dsp.normalizeAudio, accent) { on -> onUpdateDsp { it.copy(normalizeAudio = on) } }
    DspToggleRow("Audio-Reactive Visualizer", dsp.visualizerEnabled, accent) { on -> onUpdateDsp { it.copy(visualizerEnabled = on) } }
  }
}

@Composable
private fun DspSliderRow(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  accent: Color,
  onChange: (Float) -> Unit
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, color = Color(0xFFC5CCE0), fontSize = 12.sp)
      Text(valueText, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
      modifier = Modifier.height(28.dp)
    )
  }
}

@Composable
private fun DspToggleRow(label: String, checked: Boolean, accent: Color, onChecked: (Boolean) -> Unit) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 2.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(label, color = Color.White, fontSize = 13.sp)
    Switch(
      checked = checked,
      onCheckedChange = onChecked,
      colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF0A0B10), checkedTrackColor = accent)
    )
  }
}

@Composable
private fun SleepTimerPanel(
  remainingMs: Long,
  stopAtEnd: Boolean,
  accent: Color,
  onSetMinutes: (Int) -> Unit,
  onSetEndOfTrack: () -> Unit,
  onCancel: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(20.dp))
      .background(Color.Black.copy(alpha = 0.45f))
      .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
      .padding(18.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Text("Sleep Timer", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    val status = when {
      stopAtEnd -> "Pausing smoothly at end of current track"
      remainingMs > 0L -> "Fading out in ${formatTimeMs(remainingMs)}"
      else -> "Select when playback should fade out and stop"
    }
    Text(status, color = accent, fontSize = 13.sp)
    Spacer(Modifier.height(18.dp))
    val presets = listOf(10, 15, 30, 45, 60)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      presets.forEach { min ->
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.1f))
            .clickable { onSetMinutes(min) }
            .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
          Text("${min}m", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
      }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(12.dp))
          .background(if (stopAtEnd) accent else Color.White.copy(alpha = 0.1f))
          .clickable { onSetEndOfTrack() }
          .padding(horizontal = 16.dp, vertical = 10.dp)
      ) {
        Text("End of Track", color = if (stopAtEnd) Color(0xFF0A0B10) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
      }
      if (remainingMs > 0L || stopAtEnd) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF3A1D24))
            .clickable { onCancel() }
            .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
          Text("Cancel", color = Color(0xFFFF8585), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}
