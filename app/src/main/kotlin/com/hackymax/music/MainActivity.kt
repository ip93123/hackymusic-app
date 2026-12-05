package com.hackymax.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import com.hackymax.music.audio.MusicPlayerController
import com.hackymax.music.audio.OfflineVaultManager
import com.hackymax.music.data.HackyMusicDb
import com.hackymax.music.data.LocalMusicScanner
import com.hackymax.music.model.HomeShelf
import com.hackymax.music.model.MusicPlaylist
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.PlayerUiState
import com.hackymax.music.model.UpdateReleaseInfo
import com.hackymax.music.network.SelfUpdater
import com.hackymax.music.network.YtMusicClient
import com.hackymax.music.ui.AppearanceSettingsSheet
import com.hackymax.music.ui.ArtworkBox
import com.hackymax.music.ui.DynamicArtPalette
import com.hackymax.music.ui.HackyColors
import com.hackymax.music.ui.HomeGlyph
import com.hackymax.music.ui.HomeScreen
import com.hackymax.music.ui.ImportPlaylistDialog
import com.hackymax.music.ui.LibraryGlyph
import com.hackymax.music.ui.LibraryScreen
import com.hackymax.music.ui.MusicaAppearance
import com.hackymax.music.ui.NextGlyph
import com.hackymax.music.ui.NowPlayingScreen
import com.hackymax.music.ui.PauseGlyph
import com.hackymax.music.ui.PlayGlyph
import com.hackymax.music.ui.SearchGlyph
import com.hackymax.music.ui.SearchScreen
import com.hackymax.music.ui.SelfUpdateDialog
import com.hackymax.music.ui.StatsGlyph
import com.hackymax.music.ui.StatsWrappedScreen
import com.hackymax.music.ui.YtMusicSignInOverlay
import com.hackymax.music.ui.extractPaletteFromBitmap
import com.hackymax.music.ui.formatTimeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
  private var hasAudioPermission by mutableStateOf(false)
  private var pendingImportUrl by mutableStateOf<String?>(null)
  private var showNowPlaying by mutableStateOf(false)
  private var showSignInOverlay by mutableStateOf(false)
  private var showAppearanceSheet by mutableStateOf(false)

  private val permissionLauncher = registerForActivityResult(
    ActivityResultContracts.RequestMultiplePermissions()
  ) {
    hasAudioPermission = checkAudioPermission()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
    )
    MusicaAppearance.load(this)
    MusicPlayerController.init(this)
    hasAudioPermission = checkAudioPermission()
    handleIncomingIntent(intent)
    requestStartupPermissions()

    onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
      override fun handleOnBackPressed() {
        when {
          showAppearanceSheet -> showAppearanceSheet = false
          showSignInOverlay -> showSignInOverlay = false
          showNowPlaying -> showNowPlaying = false
          MusicPlayerController.state.value.isPlaying -> moveTaskToBack(true)
          else -> {
            isEnabled = false
            onBackPressedDispatcher.onBackPressed()
          }
        }
      }
    })

    setContent {
      HackyMusicRoot()
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun handleIncomingIntent(intent: Intent?) {
    val shared = when (intent?.action) {
      Intent.ACTION_VIEW -> intent.dataString
      Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
      else -> null
    }?.trim()
    if (!shared.isNullOrBlank() && (shared.contains("spotify.com") || shared.contains("youtube.com") || shared.contains("youtu.be") || shared.contains("music.apple.com"))) {
      pendingImportUrl = shared
    }
  }

  private fun checkAudioPermission(): Boolean {
    val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      Manifest.permission.READ_MEDIA_AUDIO
    } else {
      Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
  }

  private fun requestStartupPermissions() {
    val toAsk = mutableListOf<String>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        toAsk.add(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
    if (toAsk.isNotEmpty()) {
      permissionLauncher.launch(toAsk.toTypedArray())
    }
  }

  private fun requestAudioPermission() {
    val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      Manifest.permission.READ_MEDIA_AUDIO
    } else {
      Manifest.permission.READ_EXTERNAL_STORAGE
    }
    permissionLauncher.launch(arrayOf(perm))
  }

  @Composable
  private fun HackyMusicRoot() {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val playerState by MusicPlayerController.state.collectAsState()

    LaunchedEffect(showNowPlaying, showAppearanceSheet) {
      if (showNowPlaying || showAppearanceSheet) {
        focusManager.clearFocus(force = true)
      }
    }
    val downloadProgress by OfflineVaultManager.downloadProgress.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Home, 1=Search, 2=Library, 3=Wrapped
    var homeShelves by remember { mutableStateOf<List<HomeShelf>>(emptyList()) }
    var isLoadingHome by remember { mutableStateOf(false) }
    var localTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var favorites by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<MusicPlaylist>>(emptyList()) }
    var downloads by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var recentTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var isSignedIn by remember { mutableStateOf(YtMusicClient.isSignedIn()) }
    var showImportDialog by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<UpdateReleaseInfo?>(null) }

    fun refreshDbState() {
      scope.launch(Dispatchers.IO) {
        val db = HackyMusicDb.get(this@MainActivity)
        val favs = db.getFavorites()
        val pls = db.getPlaylists()
        val dls = db.getDownloadedTracks()
        val rec = db.getRecentlyPlayed(16)
        withContext(Dispatchers.Main) {
          favorites = favs
          playlists = pls
          downloads = dls
          recentTracks = rec
        }
      }
    }

    fun refreshHome() {
      scope.launch {
        isLoadingHome = true
        homeShelves = YtMusicClient.fetchHomeShelves()
        isLoadingHome = false
      }
    }

    fun scanLocal() {
      if (!hasAudioPermission) return
      scope.launch {
        localTracks = LocalMusicScanner.scanDeviceAudio(this@MainActivity)
      }
    }

    LaunchedEffect(Unit) {
      refreshDbState()
      refreshHome()
      scanLocal()
      availableUpdate = SelfUpdater.checkForUpdate("1.3.0")
    }

    LaunchedEffect(hasAudioPermission) {
      if (hasAudioPermission) scanLocal()
    }

    LaunchedEffect(pendingImportUrl) {
      if (!pendingImportUrl.isNullOrBlank()) {
        showImportDialog = true
      }
    }

    LaunchedEffect(playerState.currentTrack?.id, downloadProgress.size) {
      refreshDbState()
    }

    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(HackyColors.Bg)
    ) {
      // Main Tab Content
      Box(
        modifier = Modifier
          .fillMaxSize()
          .statusBarsPadding()
      ) {
        when (selectedTab) {
          0 -> HomeScreen(
            shelves = homeShelves,
            recentTracks = recentTracks,
            localTracks = localTracks,
            isLoadingHome = isLoadingHome,
            isSignedIn = isSignedIn,
            hasAudioPermission = hasAudioPermission,
            onPlayQueue = { q, idx ->
              MusicPlayerController.playQueue(this@MainActivity, q, idx)
              showNowPlaying = true
            },
            onOpenMix = { mix ->
              scope.launch {
                val tracks = YtMusicClient.searchSongs(mix.query, limit = 20)
                if (tracks.isNotEmpty()) {
                  MusicPlayerController.playQueue(this@MainActivity, tracks, 0)
                  showNowPlaying = true
                }
              }
            },
            onOpenImportDialog = {
              pendingImportUrl = ""
              showImportDialog = true
            },
            onOpenSignIn = { showSignInOverlay = true },
            onOpenAppearance = { showAppearanceSheet = true },
            onRequestAudioPermission = { requestAudioPermission() },
            onRefreshHome = { refreshHome() }
          )
          1 -> SearchScreen(
            localTracks = localTracks,
            currentTrackId = playerState.currentTrack?.id,
            hasActiveQueue = playerState.currentTrack != null,
            downloadProgress = downloadProgress,
            onPlayQueue = { q, idx ->
              MusicPlayerController.playQueue(this@MainActivity, q, idx)
              showNowPlaying = true
            },
            onPlayNext = { tr ->
              MusicPlayerController.playNextInQueue(tr)
              Toast.makeText(this@MainActivity, "Playing \"${tr.title}\" next", Toast.LENGTH_SHORT).show()
            },
            onDownloadTrack = { tr ->
              OfflineVaultManager.downloadTrack(this@MainActivity, tr) { refreshDbState() }
            },
            onImportLink = { link ->
              pendingImportUrl = link
              showImportDialog = true
            }
          )
          2 -> LibraryScreen(
            favorites = favorites,
            playlists = playlists,
            downloads = downloads,
            localTracks = localTracks,
            currentTrackId = playerState.currentTrack?.id,
            hasActiveQueue = playerState.currentTrack != null,
            downloadProgress = downloadProgress,
            onLoadPlaylistTracks = { id -> HackyMusicDb.get(this@MainActivity).getPlaylistTracks(id) },
            onDeletePlaylist = { id ->
              HackyMusicDb.get(this@MainActivity).deletePlaylist(id)
              refreshDbState()
            },
            onPlayQueue = { q, idx ->
              MusicPlayerController.playQueue(this@MainActivity, q, idx)
              showNowPlaying = true
            },
            onPlayNext = { tr ->
              MusicPlayerController.playNextInQueue(tr)
              Toast.makeText(this@MainActivity, "Playing \"${tr.title}\" next", Toast.LENGTH_SHORT).show()
            },
            onDownloadTrack = { tr ->
              OfflineVaultManager.downloadTrack(this@MainActivity, tr) { refreshDbState() }
            },
            onRemoveDownload = { id ->
              OfflineVaultManager.removeDownload(this@MainActivity, id)
              refreshDbState()
            },
            onOpenImportDialog = {
              pendingImportUrl = ""
              showImportDialog = true
            },
            onRescanLocal = {
              if (!hasAudioPermission) requestAudioPermission() else scanLocal()
            }
          )
          3 -> StatsWrappedScreen(
            loadStats = { days, label -> HackyMusicDb.get(this@MainActivity).getWrappedStats(days, label) },
            currentTrackId = playerState.currentTrack?.id,
            onPlayQueue = { q, idx ->
              MusicPlayerController.playQueue(this@MainActivity, q, idx)
              showNowPlaying = true
            }
          )
        }
      }

      // Floating Mini-Player + Sleek 4-Tab Bottom Navigation Bar
      Column(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(listOf(ComposeColor.Transparent, HackyColors.Bg.copy(alpha = 0.96f), HackyColors.Bg))
          )
          .navigationBarsPadding()
      ) {
        if (playerState.currentTrack != null) {
          FloatingMiniPlayer(
            state = playerState,
            onOpenNowPlaying = { showNowPlaying = true },
            onTogglePlay = { MusicPlayerController.togglePlayPause(this@MainActivity) },
            onNext = { MusicPlayerController.skipNext(this@MainActivity) },
            onPrev = { MusicPlayerController.skipPrev(this@MainActivity) }
          )
        }
        BottomNavBar(selectedTab = selectedTab, onSelect = { selectedTab = it })
      }

      // Full-Screen Living Ambient Now Playing Sheet
      AnimatedVisibility(
        visible = showNowPlaying && playerState.currentTrack != null,
        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = Modifier.zIndex(20f)
      ) {
        NowPlayingScreen(
          state = playerState,
          downloadProgress = downloadProgress,
          onClose = { showNowPlaying = false },
          onDownloadTrack = { tr ->
            if (tr.isOfflineDownloaded) {
              OfflineVaultManager.removeDownload(this@MainActivity, tr.id)
              refreshDbState()
            } else {
              OfflineVaultManager.downloadTrack(this@MainActivity, tr) { refreshDbState() }
            }
          },
          onToggleFavorite = {
            MusicPlayerController.toggleFavoriteCurrent(this@MainActivity)
            refreshDbState()
          },
          onOpenAppearance = { showAppearanceSheet = true }
        )
      }

      // Themes & Player Style Appearance Sheet
      if (showAppearanceSheet) {
        Box(modifier = Modifier.fillMaxSize().zIndex(28f).navigationBarsPadding()) {
          AppearanceSettingsSheet(
            visualizerEnabled = playerState.dsp.visualizerEnabled,
            onToggleVisualizer = { on ->
              MusicPlayerController.updateDsp(this@MainActivity) { it.copy(visualizerEnabled = on) }
            },
            onDismiss = { showAppearanceSheet = false }
          )
        }
      }

      // In-App Google / YT Music Sign-In WebView
      if (showSignInOverlay) {
        Box(modifier = Modifier.fillMaxSize().zIndex(30f).statusBarsPadding().navigationBarsPadding()) {
          YtMusicSignInOverlay(
            onClose = { showSignInOverlay = false },
            onSignInChanged = {
              isSignedIn = YtMusicClient.isSignedIn()
              refreshHome()
            }
          )
        }
      }

      // Universal Spotify / Apple / YouTube Link Importer
      if (showImportDialog) {
        ImportPlaylistDialog(
          initialUrl = pendingImportUrl.orEmpty(),
          onDismiss = {
            showImportDialog = false
            pendingImportUrl = null
          },
          onImported = { tracks ->
            refreshDbState()
            if (tracks.isNotEmpty()) {
              MusicPlayerController.playQueue(this@MainActivity, tracks, 0)
              showNowPlaying = true
            }
          }
        )
      }

      // GitHub Self-Updater Modal
      availableUpdate?.let { rel ->
        SelfUpdateDialog(release = rel, onDismiss = { availableUpdate = null })
      }
    }
  }
}

@Composable
private fun FloatingMiniPlayer(
  state: PlayerUiState,
  onOpenNowPlaying: () -> Unit,
  onTogglePlay: () -> Unit,
  onNext: () -> Unit,
  onPrev: () -> Unit
) {
  val track = state.currentTrack ?: return
  var pal by remember(track.id) { mutableStateOf(DynamicArtPalette()) }
  val frac = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
  var swipeAccum = 0f

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 10.dp, vertical = 4.dp)
      .clip(RoundedCornerShape(18.dp))
      .background(
        Brush.horizontalGradient(listOf(pal.primary.copy(alpha = 0.88f), HackyColors.SurfaceElevated))
      )
      .border(1.dp, ComposeColor.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
      .pointerInput(track.id) {
        detectHorizontalDragGestures(
          onDragStart = { swipeAccum = 0f },
          onHorizontalDrag = { _, amt -> swipeAccum += amt },
          onDragEnd = {
            if (swipeAccum < -90f) onNext()
            else if (swipeAccum > 90f) onPrev()
          }
        )
      }
      .clickable(onClick = onOpenNowPlaying)
      .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      ArtworkBox(
        artworkUrl = track.bestArtworkUrl,
        cornerRadius = 9.dp,
        modifier = Modifier.size(42.dp),
        onBitmapLoaded = { pal = extractPaletteFromBitmap(it) }
      )
      Spacer(Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(track.title, color = ComposeColor.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          "${track.artist}  •  ${formatTimeMs(state.positionMs)} / ${formatTimeMs(state.durationMs)}",
          color = ComposeColor(0xFFD0D6E8),
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      Box(
        modifier = Modifier
          .size(38.dp)
          .clip(RoundedCornerShape(12.dp))
          .clickable(onClick = onTogglePlay),
        contentAlignment = Alignment.Center
      ) {
        if (state.isLoading) {
          CircularProgressIndicator(color = ComposeColor.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else if (state.isPlaying) {
          PauseGlyph(color = ComposeColor.White, modifier = Modifier.size(18.dp))
        } else {
          PlayGlyph(color = ComposeColor.White, modifier = Modifier.size(18.dp))
        }
      }
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(RoundedCornerShape(12.dp))
          .clickable(onClick = onNext),
        contentAlignment = Alignment.Center
      ) {
        NextGlyph(color = ComposeColor.White, modifier = Modifier.size(16.dp))
      }
    }
    Spacer(Modifier.height(6.dp))
    Canvas(modifier = Modifier.fillMaxWidth().height(2.5.dp)) {
      drawRoundRect(ComposeColor.White.copy(alpha = 0.22f), Offset.Zero, size, CornerRadius(4f))
      if (frac > 0f) {
        drawRoundRect(pal.accent, Offset.Zero, Size(size.width * frac, size.height), CornerRadius(4f))
      }
    }
  }
}

@Composable
private fun BottomNavBar(selectedTab: Int, onSelect: (Int) -> Unit) {
  val items = listOf("Home", "Search", "Library", "Wrapped")
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(58.dp)
      .padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.SpaceAround,
    verticalAlignment = Alignment.CenterVertically
  ) {
    items.forEachIndexed { idx, label ->
      val active = selectedTab == idx
      val tint = if (active) ComposeColor.White else HackyColors.TextSecondary
      Column(
        modifier = Modifier
          .clip(RoundedCornerShape(12.dp))
          .clickable { onSelect(idx) }
          .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        when (idx) {
          0 -> HomeGlyph(tint, Modifier.size(20.dp))
          1 -> SearchGlyph(tint, Modifier.size(20.dp))
          2 -> LibraryGlyph(tint, Modifier.size(20.dp))
          else -> StatsGlyph(tint, Modifier.size(20.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = tint, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
      }
    }
  }
}
