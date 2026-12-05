package com.hackymax.music.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class NowPlayingPanel { NONE, LYRICS, UP_NEXT, EFFECTS, SLEEP }

@Composable
fun NowPlayingScreen(
  state: PlayerUiState,
  downloadProgress: Map<String, Float>,
  onClose: () -> Unit,
  onDownloadTrack: (MusicTrack) -> Unit,
  onToggleFavorite: () -> Unit,
  onOpenAppearance: () -> Unit
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val track = state.currentTrack ?: return
  val playerStyle = MusicaAppearance.nowPlayingStyle

  fun pulseHaptic() {
    if (MusicaAppearance.hapticsEnabled) {
      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
  }

  // Optional Keep Screen On while Now Playing is open (ideal for Lyrics / Vinyl)
  val keepScreenOn = MusicaAppearance.keepScreenOnInPlayer
  DisposableEffect(keepScreenOn) {
    val activity = context as? Activity
    if (keepScreenOn) {
      activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    onDispose {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }

  var palette by remember(track.id) { mutableStateOf(DynamicArtPalette()) }
  val animPrimary by animateColorAsState(palette.primary, tween(700), label = "bgPrimary")
  val animSecondary by animateColorAsState(palette.secondary, tween(700), label = "bgSecondary")
  val animAccent by animateColorAsState(palette.accent, tween(700), label = "bgAccent")

  var activePanel by remember { mutableStateOf(NowPlayingPanel.NONE) }
  var lyricsResult by remember(track.id) { mutableStateOf<LyricsResult?>(null) }
  var isLoadingLyrics by remember(track.id) { mutableStateOf(false) }
  var showTranslation by remember(track.id) { mutableStateOf(false) }
  var isTranslating by remember(track.id) { mutableStateOf(false) }
  var showDoubleTapHeart by remember { mutableStateOf(false) }

  LaunchedEffect(showDoubleTapHeart) {
    if (showDoubleTapHeart) {
      delay(650)
      showDoubleTapHeart = false
    }
  }

  LaunchedEffect(track.id, activePanel) {
    if (activePanel == NowPlayingPanel.LYRICS && lyricsResult == null && !isLoadingLyrics) {
      isLoadingLyrics = true
      lyricsResult = LyricsClient.fetchLyrics(context, track)
      isLoadingLyrics = false
    }
  }

  // Continuous gentle ambient mesh drift
  val infinite = rememberInfiniteTransition(label = "ambientMesh")
  val driftPhase by infinite.animateFloat(
    initialValue = 0f,
    targetValue = (2.0 * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 14000, easing = LinearEasing),
      repeatMode = AnimRepeatMode.Restart
    ),
    label = "driftPhase"
  )

  var isDraggingSeek by remember { mutableStateOf(false) }
  var dragFrac by remember { mutableFloatStateOf(0f) }
  val durMs = state.durationMs.coerceAtLeast(0L)
  val posMs = if (isDraggingSeek && durMs > 0L) (dragFrac * durMs).toLong() else state.positionMs
  val seekFrac = if (isDraggingSeek) dragFrac else if (durMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f

  val effectiveAccent = if (playerStyle == NowPlayingStyle.OLED_MINIMAL) HackyColors.Accent else animAccent

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(if (playerStyle == NowPlayingStyle.OLED_MINIMAL) Color.Black else HackyColors.Bg)
      .clickable(enabled = true, onClick = {})
  ) {
    // 1. Living Background Layer per selected Now Playing Style
    when (playerStyle) {
      NowPlayingStyle.AURORA_MESH, NowPlayingStyle.VINYL_SPIN -> {
        Canvas(modifier = Modifier.fillMaxSize()) {
          val w = size.width
          val h = size.height
          val c1 = Offset(
            x = w * (0.28f + 0.14f * cos(driftPhase)),
            y = h * (0.22f + 0.08f * sin(driftPhase))
          )
          val c2 = Offset(
            x = w * (0.76f + 0.12f * sin(driftPhase * 0.8f)),
            y = h * (0.42f + 0.10f * cos(driftPhase * 0.8f))
          )
          val c3 = Offset(
            x = w * (0.45f + 0.16f * cos(driftPhase * 0.6f + 1.4f)),
            y = h * (0.78f + 0.06f * sin(driftPhase * 0.6f))
          )
          drawRect(
            brush = Brush.verticalGradient(
              listOf(animPrimary.copy(alpha = 0.72f), Color(0xFF0A0B12), HackyColors.Bg)
            )
          )
          drawCircle(
            brush = Brush.radialGradient(
              colors = listOf(animAccent.copy(alpha = 0.42f), Color.Transparent),
              center = c1,
              radius = w * 0.85f
            ),
            radius = w * 0.85f,
            center = c1
          )
          drawCircle(
            brush = Brush.radialGradient(
              colors = listOf(animSecondary.copy(alpha = 0.55f), Color.Transparent),
              center = c2,
              radius = w * 0.82f
            ),
            radius = w * 0.82f,
            center = c2
          )
          drawCircle(
            brush = Brush.radialGradient(
              colors = listOf(animPrimary.copy(alpha = 0.36f), Color.Transparent),
              center = c3,
              radius = w * 0.75f
            ),
            radius = w * 0.75f,
            center = c3
          )
        }
      }
      NowPlayingStyle.FULL_BLEED -> {
        // Full-bleed Cinema artwork backdrop with dark vignette
        ArtworkBox(
          artworkUrl = track.bestArtworkUrl,
          cornerRadius = 0.dp,
          modifier = Modifier
            .fillMaxSize()
            .alpha(0.36f)
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                colors = listOf(
                  Color.Black.copy(alpha = 0.45f),
                  animPrimary.copy(alpha = 0.55f),
                  Color(0xFF07080D).copy(alpha = 0.94f),
                  Color(0xFF05060A)
                )
              )
            )
        )
      }
      NowPlayingStyle.OLED_MINIMAL -> {
        // Pure pitch-black OLED with an ultra-subtle top radial whisper
        Canvas(modifier = Modifier.fillMaxSize()) {
          drawCircle(
            brush = Brush.radialGradient(
              colors = listOf(HackyColors.Accent.copy(alpha = 0.14f), Color.Transparent),
              center = Offset(size.width * 0.5f, size.height * 0.12f),
              radius = size.width * 0.65f
            ),
            radius = size.width * 0.65f,
            center = Offset(size.width * 0.5f, size.height * 0.12f)
          )
        }
      }
    }

    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .navigationBarsPadding()
        .padding(horizontal = 22.dp)
    ) {
      // Top Bar (supports swipe-down to dismiss)
      var downDrag = 0f
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .pointerInput(Unit) {
            detectVerticalDragGestures(
              onDragStart = { downDrag = 0f },
              onVerticalDrag = { _, amt -> downDrag += amt },
              onDragEnd = { if (downDrag > 90f) onClose() }
            )
          }
          .padding(top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .clickable { onClose() },
          contentAlignment = Alignment.Center
        ) {
          ChevronDownGlyph(color = Color.White, modifier = Modifier.size(20.dp))
        }

        Column(
          modifier = Modifier.weight(1f),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          val sourceTag = when {
            track.isOfflineDownloaded -> "Offline Vault"
            track.source == TrackSource.LOCAL -> "On Phone"
            track.source == TrackSource.SPOTIFY_MATCHED -> "Spotify • Studio Audio"
            else -> "Musica Hi-Res"
          }
          Text(sourceTag, color = Color(0xFFE0E4F0), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
          Text(playerStyle.title, color = effectiveAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        // Theme / Style Appearance Sheet Button
        Box(
          modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .clickable {
              pulseHaptic()
              onOpenAppearance()
            },
          contentAlignment = Alignment.Center
        ) {
          PaletteGlyph(color = Color.White, modifier = Modifier.size(18.dp))
        }

        Spacer(Modifier.width(8.dp))

        // Share Track Button
        Box(
          modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .clickable {
              pulseHaptic()
              val link = track.youtubeId?.let { "https://music.youtube.com/watch?v=$it" } ?: ""
              val shareText = if (link.isNotBlank()) {
                "Listening to ${track.title} by ${track.artist} on Musica\n$link"
              } else {
                "Listening to ${track.title} by ${track.artist} on Musica"
              }
              val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
              }
              runCatching { context.startActivity(Intent.createChooser(intent, "Share Track")) }
            },
          contentAlignment = Alignment.Center
        ) {
          ShareGlyph(color = Color.White, modifier = Modifier.size(17.dp))
        }

        if (!track.isLocal) {
          Spacer(Modifier.width(8.dp))
          val dlPct = downloadProgress[track.id]
          Box(
            modifier = Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(Color.White.copy(alpha = 0.08f))
              .clickable {
                pulseHaptic()
                onDownloadTrack(track)
              },
            contentAlignment = Alignment.Center
          ) {
            if (dlPct != null) {
              CircularProgressIndicator(
                progress = { dlPct },
                color = effectiveAccent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
              )
            } else {
              DownloadGlyph(
                done = track.isOfflineDownloaded,
                color = if (track.isOfflineDownloaded) HackyColors.SpotifyGreen else Color.White,
                modifier = Modifier.size(18.dp)
              )
            }
          }
        }
      }

      // Main Center Area: Dynamic Artwork / Vinyl OR Active Sub-Panel
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f),
        contentAlignment = Alignment.Center
      ) {
        when (activePanel) {
          NowPlayingPanel.NONE -> {
            val artScale by animateFloatAsState(
              targetValue = if (state.isPlaying) 1f else 0.93f,
              animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
              label = "artScale"
            )
            var swipeAccum = 0f

            Box(
              modifier = Modifier
                .fillMaxWidth()
                .pointerInput(track.id) {
                  detectHorizontalDragGestures(
                    onDragStart = { swipeAccum = 0f },
                    onHorizontalDrag = { _, dragAmount -> swipeAccum += dragAmount },
                    onDragEnd = {
                      if (swipeAccum < -110f) {
                        pulseHaptic()
                        MusicPlayerController.skipNext(context)
                      } else if (swipeAccum > 110f) {
                        pulseHaptic()
                        MusicPlayerController.skipPrev(context)
                      }
                    }
                  )
                }
                .pointerInput(track.id) {
                  detectTapGestures(
                    onDoubleTap = {
                      pulseHaptic()
                      if (!track.isFavorite) onToggleFavorite()
                      showDoubleTapHeart = true
                    }
                  )
                },
              contentAlignment = Alignment.Center
            ) {
              if (playerStyle == NowPlayingStyle.VINYL_SPIN) {
                VinylDiscArtwork(
                  artworkUrl = track.bestArtworkUrl,
                  isPlaying = state.isPlaying,
                  accent = effectiveAccent,
                  onBitmapLoaded = { bmp -> palette = extractPaletteFromBitmap(bmp) }
                )
              } else {
                // Soft colored halo glow behind artwork
                if (playerStyle != NowPlayingStyle.OLED_MINIMAL) {
                  Canvas(
                    modifier = Modifier
                      .fillMaxWidth(0.95f)
                      .aspectRatio(1f)
                  ) {
                    drawCircle(
                      brush = Brush.radialGradient(
                        colors = listOf(effectiveAccent.copy(alpha = 0.30f), Color.Transparent),
                        center = center,
                        radius = size.minDimension * 0.56f
                      )
                    )
                  }
                }
                Box(
                  modifier = Modifier
                    .fillMaxWidth(0.90f)
                    .aspectRatio(1f)
                    .scale(artScale)
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                      width = if (playerStyle == NowPlayingStyle.OLED_MINIMAL) 1.5.dp else 1.dp,
                      color = if (playerStyle == NowPlayingStyle.OLED_MINIMAL) effectiveAccent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.18f),
                      shape = RoundedCornerShape(26.dp)
                    )
                ) {
                  ArtworkBox(
                    artworkUrl = track.bestArtworkUrl,
                    cornerRadius = 26.dp,
                    modifier = Modifier.fillMaxSize(),
                    onBitmapLoaded = { bmp -> palette = extractPaletteFromBitmap(bmp) }
                  )
                  // Audio-Reactive 24-Bar Visualizer overlay at bottom of artwork
                  if (state.dsp.visualizerEnabled) {
                    Box(
                      modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(58.dp)
                        .background(
                          Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                      AudioVisualizerBars(
                        levels = state.visualizerLevels,
                        barColor = effectiveAccent,
                        modifier = Modifier.fillMaxSize()
                      )
                    }
                  }
                }
              }

              // Double-Tap Heart Pop Animation
              androidx.compose.animation.AnimatedVisibility(
                visible = showDoubleTapHeart,
                enter = scaleIn(spring(dampingRatio = 0.55f)) + fadeIn(),
                exit = scaleOut() + fadeOut()
              ) {
                Box(
                  modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                  contentAlignment = Alignment.Center
                ) {
                  HeartGlyph(filled = true, color = effectiveAccent, modifier = Modifier.size(52.dp))
                }
              }
            }
          }
          NowPlayingPanel.LYRICS -> {
            LyricsPanel(
              result = lyricsResult,
              isLoading = isLoadingLyrics,
              positionMs = state.positionMs,
              accent = effectiveAccent,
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
              onCopyLyrics = {
                val cur = lyricsResult ?: return@LyricsPanel
                val text = if (cur.syncedLines.isNotEmpty()) {
                  cur.syncedLines.joinToString("\n") { it.text }
                } else {
                  cur.plainLyrics
                }
                if (text.isNotBlank()) {
                  val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                  cb?.setPrimaryClip(ClipData.newPlainText("Lyrics", text))
                  Toast.makeText(context, "Lyrics copied", Toast.LENGTH_SHORT).show()
                }
              },
              onSeekLine = { ms -> MusicPlayerController.seekTo(context, ms) }
            )
          }
          NowPlayingPanel.UP_NEXT -> {
            UpNextPanel(
              queue = state.queue,
              currentIndex = state.currentIndex,
              accent = effectiveAccent,
              onJump = { idx -> MusicPlayerController.jumpToIndex(context, idx) },
              onRemove = { idx -> MusicPlayerController.removeFromQueue(idx) }
            )
          }
          NowPlayingPanel.EFFECTS -> {
            ProEffectsPanel(
              state = state,
              accent = effectiveAccent,
              onSelectPreset = { p -> MusicPlayerController.applyDspPreset(context, p) },
              onUpdateDsp = { transform -> MusicPlayerController.updateDsp(context, transform) }
            )
          }
          NowPlayingPanel.SLEEP -> {
            SleepTimerPanel(
              remainingMs = state.sleepTimerRemainingMs,
              stopAtEnd = state.sleepStopAtTrackEnd,
              accent = effectiveAccent,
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
            fontSize = 21.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Spacer(Modifier.height(2.dp))
          Text(
            text = state.errorMessage?.let { "$it • Tap to retry" } ?: track.artist,
            color = if (state.errorMessage != null) Color(0xFFFF7A7A) else Color(0xFFC2C8DC),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (state.errorMessage != null) {
              Modifier.clickable {
                pulseHaptic()
                MusicPlayerController.togglePlayPause(context)
              }
            } else Modifier
          )
        }
        Spacer(Modifier.width(10.dp))
        Box(
          modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (track.isFavorite) effectiveAccent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
            .clickable {
              pulseHaptic()
              onToggleFavorite()
            },
          contentAlignment = Alignment.Center
        ) {
          HeartGlyph(
            filled = track.isFavorite,
            color = if (track.isFavorite) effectiveAccent else Color(0xFFD0D6E8),
            modifier = Modifier.size(22.dp)
          )
        }
      }

      Spacer(Modifier.height(12.dp))

      // Expressive Wave or Classic Slim Seekbar
      ModernSeekBar(
        progress = seekFrac,
        isPlaying = state.isPlaying,
        isDragging = isDraggingSeek,
        wavyEnabled = MusicaAppearance.wavySeekbar,
        accentColor = effectiveAccent,
        onTapFraction = { f ->
          if (durMs > 0L) MusicPlayerController.seekTo(context, (f * durMs).toLong())
        },
        onDragStart = { f ->
          isDraggingSeek = true
          dragFrac = f
        },
        onDrag = { f ->
          isDraggingSeek = true
          dragFrac = f
        },
        onDragEnd = {
          if (durMs > 0L) MusicPlayerController.seekTo(context, (dragFrac * durMs).toLong())
          isDraggingSeek = false
        },
        onDragCancel = { isDraggingSeek = false }
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(formatTimeMs(posMs), color = Color(0xFFACB3C8), fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Text(formatTimeMs(durMs), color = Color(0xFFACB3C8), fontSize = 11.sp, fontWeight = FontWeight.Medium)
      }

      Spacer(Modifier.height(10.dp))

      // Transport Controls: Shuffle | Prev | Dynamic Play/Pause Pill | Next | Repeat
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (state.shuffleEnabled) effectiveAccent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable {
              pulseHaptic()
              MusicPlayerController.toggleShuffle()
            },
          contentAlignment = Alignment.Center
        ) {
          ShuffleGlyph(
            color = if (state.shuffleEnabled) effectiveAccent else Color(0xFF9EA6BC),
            modifier = Modifier.size(20.dp)
          )
        }

        Box(
          modifier = Modifier
            .size(50.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .clickable {
              pulseHaptic()
              MusicPlayerController.skipPrev(context)
            },
          contentAlignment = Alignment.Center
        ) {
          PrevGlyph(color = Color.White, modifier = Modifier.size(22.dp))
        }

        Box(
          modifier = Modifier
            .width(86.dp)
            .height(60.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
              Brush.linearGradient(
                listOf(Color.White, Color(0xFFEBEFF8))
              )
            )
            .clickable {
              pulseHaptic()
              MusicPlayerController.togglePlayPause(context)
            },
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
            .size(50.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .clickable {
              pulseHaptic()
              MusicPlayerController.skipNext(context)
            },
          contentAlignment = Alignment.Center
        ) {
          NextGlyph(color = Color.White, modifier = Modifier.size(22.dp))
        }

        Box(
          modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (state.repeatMode != RepeatMode.OFF) effectiveAccent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable {
              pulseHaptic()
              MusicPlayerController.cycleRepeat()
            },
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RepeatGlyph(
              color = if (state.repeatMode != RepeatMode.OFF) effectiveAccent else Color(0xFF9EA6BC),
              modifier = Modifier.size(20.dp)
            )
            if (state.repeatMode == RepeatMode.ONE) {
              Text("1", color = effectiveAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
          }
        }
      }

      Spacer(Modifier.height(14.dp))

      // Bottom Frosted Feature Pills: Lyrics | Up next | Effects | Speed | Sleep | Style
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        NowPlayingPill("Lyrics", activePanel == NowPlayingPanel.LYRICS, effectiveAccent) {
          pulseHaptic()
          activePanel = if (activePanel == NowPlayingPanel.LYRICS) NowPlayingPanel.NONE else NowPlayingPanel.LYRICS
        }
        NowPlayingPill("Up next (${state.queue.size})", activePanel == NowPlayingPanel.UP_NEXT, effectiveAccent) {
          pulseHaptic()
          activePanel = if (activePanel == NowPlayingPanel.UP_NEXT) NowPlayingPanel.NONE else NowPlayingPanel.UP_NEXT
        }
        val dspActive = state.dsp.preset != DspPreset.FLAT || state.dsp.eqEnabled || state.dsp.bassBoostStrength > 0 || state.dsp.reverbPreset > 0 || state.dsp.audio8dEnabled || state.dsp.speed != 1f
        NowPlayingPill(if (dspActive) "Effects • On" else "Effects", activePanel == NowPlayingPanel.EFFECTS, effectiveAccent) {
          pulseHaptic()
          activePanel = if (activePanel == NowPlayingPanel.EFFECTS) NowPlayingPanel.NONE else NowPlayingPanel.EFFECTS
        }
        // Quick One-Tap Speed Cycle Chip
        val speedLabel = "${String.format("%.2f", state.dsp.speed).trimEnd('0').trimEnd('.')}x"
        NowPlayingPill(speedLabel, state.dsp.speed != 1.0f, effectiveAccent) {
          pulseHaptic()
          val presets = listOf(1.0f, 1.15f, 1.25f, 1.5f, 0.85f)
          val curIdx = presets.indexOfFirst { kotlin.math.abs(it - state.dsp.speed) < 0.04f }
          val nextSpeed = presets[(curIdx + 1) % presets.size]
          MusicPlayerController.updateDsp(context) { it.copy(speed = nextSpeed) }
        }
        val sleepLabel = when {
          state.sleepStopAtTrackEnd -> "Sleep • End"
          state.sleepTimerRemainingMs > 0L -> "Sleep • ${(state.sleepTimerRemainingMs / 60_000L) + 1}m"
          else -> "Sleep"
        }
        NowPlayingPill(sleepLabel, activePanel == NowPlayingPanel.SLEEP, effectiveAccent) {
          pulseHaptic()
          activePanel = if (activePanel == NowPlayingPanel.SLEEP) NowPlayingPanel.NONE else NowPlayingPanel.SLEEP
        }
        // One-Tap Now Playing Style Switcher
        NowPlayingPill("Style: ${playerStyle.title}", false, effectiveAccent) {
          pulseHaptic()
          MusicaAppearance.cycleNowPlayingStyle(context)
        }
      }
    }
  }
}

@Composable
private fun VinylDiscArtwork(
  artworkUrl: String?,
  isPlaying: Boolean,
  accent: Color,
  onBitmapLoaded: (android.graphics.Bitmap?) -> Unit
) {
  var rotationDeg by remember { mutableFloatStateOf(0f) }
  LaunchedEffect(isPlaying) {
    while (isActive && isPlaying) {
      rotationDeg = (rotationDeg + 0.9f) % 360f
      delay(16L)
    }
  }

  val tonearmAngle by animateFloatAsState(
    targetValue = if (isPlaying) 22f else 0f,
    animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
    label = "tonearm"
  )

  Box(
    modifier = Modifier
      .fillMaxWidth(0.90f)
      .aspectRatio(1f),
    contentAlignment = Alignment.Center
  ) {
    // Rotating Vinyl Disc + Center Artwork Label
    Box(
      modifier = Modifier
        .fillMaxSize(0.92f)
        .rotate(rotationDeg)
        .clip(CircleShape),
      contentAlignment = Alignment.Center
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val r = size.minDimension / 2f
        // Outer vinyl body
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(Color(0xFF1F212B), Color(0xFF090A0F), Color(0xFF14161E)),
            center = center,
            radius = r
          ),
          radius = r
        )
        // Subtle specular sheen strictly inside vinyl grooves
        val sheenInset = r * 0.22f
        drawArc(
          brush = Brush.sweepGradient(
            listOf(
              Color.Transparent,
              Color.White.copy(alpha = 0.12f),
              Color.Transparent,
              accent.copy(alpha = 0.14f),
              Color.Transparent
            )
          ),
          startAngle = 0f,
          sweepAngle = 360f,
          useCenter = false,
          topLeft = Offset(sheenInset, sheenInset),
          size = Size(size.width - sheenInset * 2f, size.height - sheenInset * 2f),
          style = Stroke(width = r * 0.34f)
        )
        // Concentric vinyl grooves
        for (i in 1..9) {
          val gr = r * (0.48f + i * 0.052f)
          drawCircle(
            color = Color.White.copy(alpha = if (i % 2 == 0) 0.08f else 0.035f),
            radius = gr,
            style = Stroke(width = 1.1.dp.toPx())
          )
        }
        // Accent rim ring
        drawCircle(
          color = accent.copy(alpha = 0.55f),
          radius = r - 1.5.dp.toPx(),
          style = Stroke(width = 2.dp.toPx())
        )
      }

      // Center Album Artwork Label
      ArtworkBox(
        artworkUrl = artworkUrl,
        cornerRadius = 999.dp,
        modifier = Modifier
          .fillMaxSize(0.46f)
          .clip(CircleShape)
          .border(2.5.dp, Color(0xFF0A0B10), CircleShape),
        onBitmapLoaded = onBitmapLoaded
      )

      // Center spindle hole
      Box(
        modifier = Modifier
          .size(16.dp)
          .clip(CircleShape)
          .background(Color(0xFF090A0F))
          .border(2.dp, Color.White.copy(alpha = 0.45f), CircleShape)
      )
    }

    // Animated Pivoting Tonearm (top-right corner)
    Canvas(modifier = Modifier.fillMaxSize()) {
      val pivot = Offset(size.width * 0.87f, size.height * 0.13f)
      val rad = Math.toRadians((115.0 + tonearmAngle))
      val armLen = size.minDimension * 0.36f
      val tip = Offset(
        x = pivot.x + (cos(rad) * armLen).toFloat(),
        y = pivot.y + (sin(rad) * armLen).toFloat()
      )
      drawCircle(Color(0xFF282C3D), radius = 14.dp.toPx(), center = pivot)
      drawCircle(Color.White.copy(alpha = 0.35f), radius = 14.dp.toPx(), center = pivot, style = Stroke(1.5.dp.toPx()))
      drawLine(Color(0xFFD5DAE8), start = pivot, end = tip, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
      drawCircle(accent, radius = 6.dp.toPx(), center = tip)
    }
  }
}

@Composable
private fun ModernSeekBar(
  progress: Float,
  isPlaying: Boolean,
  isDragging: Boolean,
  wavyEnabled: Boolean,
  accentColor: Color,
  onTapFraction: (Float) -> Unit,
  onDragStart: (Float) -> Unit,
  onDrag: (Float) -> Unit,
  onDragEnd: () -> Unit,
  onDragCancel: () -> Unit
) {
  val infinite = rememberInfiniteTransition(label = "waveSeek")
  val waveShift by infinite.animateFloat(
    initialValue = 0f,
    targetValue = (2.0 * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1600, easing = LinearEasing),
      repeatMode = AnimRepeatMode.Restart
    ),
    label = "waveShift"
  )
  val waveAmp by animateFloatAsState(
    targetValue = if (wavyEnabled && isPlaying && !isDragging) 3.2f else 0f,
    animationSpec = tween(320),
    label = "waveAmp"
  )

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(28.dp)
      .pointerInput(Unit) {
        detectTapGestures { off ->
          if (size.width > 0) onTapFraction((off.x / size.width.toFloat()).coerceIn(0f, 1f))
        }
      }
      .pointerInput(Unit) {
        detectHorizontalDragGestures(
          onDragStart = { off ->
            if (size.width > 0) onDragStart((off.x / size.width.toFloat()).coerceIn(0f, 1f))
          },
          onDragEnd = onDragEnd,
          onDragCancel = onDragCancel,
          onHorizontalDrag = { change, _ ->
            change.consume()
            if (size.width > 0) onDrag((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
          }
        )
      }
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val cy = size.height / 2f
      val trackH = 3.5.dp.toPx()
      val r = if (isDragging) 7.5.dp.toPx() else 5.5.dp.toPx()
      val sx = r
      val ex = (w - r).coerceAtLeast(sx + 1f)
      val tw = ex - sx
      val fw = tw * progress.coerceIn(0f, 1f)

      // Unplayed track
      drawRoundRect(
        color = Color.White.copy(alpha = 0.22f),
        topLeft = Offset(sx + fw, cy - trackH / 2f),
        size = Size((tw - fw).coerceAtLeast(0f), trackH),
        cornerRadius = CornerRadius(trackH)
      )

      // Played track (Expressive Wave or Crisp Line)
      if (fw > 1f) {
        if (waveAmp > 0.15f) {
          val path = Path()
          val ampPx = waveAmp.dp.toPx()
          val freq = 0.085f
          val steps = (fw / 4f).toInt().coerceIn(8, 120)
          for (i in 0..steps) {
            val x = sx + (fw * i / steps)
            val taper = if (i > steps - 4) (steps - i) / 4f else 1f
            val y = cy + sin(x * freq - waveShift) * ampPx * taper
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
          }
          drawPath(
            path = path,
            color = accentColor,
            style = Stroke(width = trackH, cap = StrokeCap.Round)
          )
        } else {
          drawRoundRect(
            color = Color.White,
            topLeft = Offset(sx, cy - trackH / 2f),
            size = Size(fw, trackH),
            cornerRadius = CornerRadius(trackH)
          )
        }
      }

      // Glowing Thumb
      drawCircle(accentColor.copy(alpha = 0.35f), radius = r * 1.65f, center = Offset(sx + fw, cy))
      drawCircle(Color.White, radius = r, center = Offset(sx + fw, cy))
    }
  }
}

@Composable
private fun NowPlayingPill(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .clip(RoundedCornerShape(999.dp))
      .background(if (selected) accent.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.09f))
      .border(1.dp, if (selected) accent else Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 9.dp)
  ) {
    Text(
      text = label,
      color = if (selected) Color.White else Color(0xFFD7DCEB),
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
  onCopyLyrics: () -> Unit,
  onSeekLine: (Long) -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(22.dp))
      .background(Color.Black.copy(alpha = 0.46f))
      .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
      .padding(14.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text("Synced Lyrics", color = Color(0xFFD5DCEB), fontSize = 13.sp, fontWeight = FontWeight.Bold)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable { onCopyLyrics() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
          Text("Copy", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (showTranslation) accent.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.10f))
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
      LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 14.dp)) {
        itemsIndexed(result.syncedLines) { idx, line ->
          val isCur = idx == activeIdx
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(if (isCur) accent.copy(alpha = 0.12f) else Color.Transparent)
              .clickable { onSeekLine(line.timeMs) }
              .padding(vertical = 8.dp, horizontal = 8.dp)
          ) {
            Text(
              text = line.text,
              color = if (isCur) Color.White else Color.White.copy(alpha = 0.38f),
              fontSize = if (isCur) 21.sp else 16.sp,
              fontWeight = if (isCur) FontWeight.ExtraBold else FontWeight.Medium,
              lineHeight = if (isCur) 27.sp else 21.sp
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
        Text(result.plainLyrics, color = Color(0xFFE5E9F5), fontSize = 15.sp, lineHeight = 23.sp)
      }
    }
  }
}

@Composable
private fun UpNextPanel(
  queue: List<MusicTrack>,
  currentIndex: Int,
  accent: Color,
  onJump: (Int) -> Unit,
  onRemove: (Int) -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(22.dp))
      .background(Color.Black.copy(alpha = 0.46f))
      .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
  ) {
    Text(
      "Up Next Queue (${queue.size})",
      color = Color(0xFFD5DCEB),
      fontSize = 13.sp,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(14.dp)
    )
    LazyColumn {
      itemsIndexed(queue, key = { i, t -> "q_${i}_${t.id}" }) { idx, tr ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(if (idx == currentIndex) accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable { onJump(idx) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          ArtworkBox(artworkUrl = tr.bestArtworkUrl, cornerRadius = 8.dp, modifier = Modifier.size(42.dp))
          Spacer(Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(tr.title, color = if (idx == currentIndex) accent else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
      .clip(RoundedCornerShape(22.dp))
      .background(Color.Black.copy(alpha = 0.50f))
      .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
      .verticalScroll(rememberScrollState())
      .padding(14.dp)
  ) {
    Text("Pro Sound Effects & DSP", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))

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
      .clip(RoundedCornerShape(22.dp))
      .background(Color.Black.copy(alpha = 0.48f))
      .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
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
