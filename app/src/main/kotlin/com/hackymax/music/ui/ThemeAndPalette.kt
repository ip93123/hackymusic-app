package com.hackymax.music.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hackymax.music.audio.MusicPlayerController
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class AppThemeId(
  val title: String,
  val subtitle: String,
  val bg: Color,
  val surface: Color,
  val surfaceElevated: Color,
  val border: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val accent: Color,
  val accentWarm: Color
) {
  MUSICA_NEON(
    title = "Musica Neon",
    subtitle = "Signature magenta & violet",
    bg = Color(0xFF090A0F),
    surface = Color(0xFF13151E),
    surfaceElevated = Color(0xFF1B1E2B),
    border = Color(0xFF272B3B),
    textPrimary = Color(0xFFF6F7FB),
    textSecondary = Color(0xFF9EA4B8),
    accent = Color(0xFFFF3B7F),
    accentWarm = Color(0xFFB52BFF)
  ),
  AMOLED_BLACK(
    title = "AMOLED Pure",
    subtitle = "True pitch-black OLED",
    bg = Color(0xFF000000),
    surface = Color(0xFF0A0B0F),
    surfaceElevated = Color(0xFF14161F),
    border = Color(0xFF222533),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF969DB2),
    accent = Color(0xFFFF4D8D),
    accentWarm = Color(0xFF00E5FF)
  ),
  MIDNIGHT_OCEAN(
    title = "Midnight Ocean",
    subtitle = "Deep sapphire & cyan glow",
    bg = Color(0xFF060C17),
    surface = Color(0xFF0E1728),
    surfaceElevated = Color(0xFF152238),
    border = Color(0xFF233552),
    textPrimary = Color(0xFFF2F7FF),
    textSecondary = Color(0xFF8FA7C7),
    accent = Color(0xFF29D8FF),
    accentWarm = Color(0xFF5B7CFF)
  ),
  EMERALD_PULSE(
    title = "Emerald Pulse",
    subtitle = "Velvet forest & neon mint",
    bg = Color(0xFF06100C),
    surface = Color(0xFF0E1C16),
    surfaceElevated = Color(0xFF152820),
    border = Color(0xFF223D31),
    textPrimary = Color(0xFFF3FBF7),
    textSecondary = Color(0xFF8EB0A0),
    accent = Color(0xFF1ED760),
    accentWarm = Color(0xFF00E5B4)
  ),
  SUNSET_VELVET(
    title = "Sunset Velvet",
    subtitle = "Warm plum, coral & gold",
    bg = Color(0xFF11080E),
    surface = Color(0xFF1C1018),
    surfaceElevated = Color(0xFF281722),
    border = Color(0xFF3E2434),
    textPrimary = Color(0xFFFFF6F3),
    textSecondary = Color(0xFFBFA1AD),
    accent = Color(0xFFFF6B4A),
    accentWarm = Color(0xFFFFB347)
  ),
  ROYAL_AMETHYST(
    title = "Royal Amethyst",
    subtitle = "Deep indigo & electric orchid",
    bg = Color(0xFF0B0716),
    surface = Color(0xFF150F27),
    surfaceElevated = Color(0xFF20183A),
    border = Color(0xFF332757),
    textPrimary = Color(0xFFF8F5FF),
    textSecondary = Color(0xFFA79BC7),
    accent = Color(0xFFB36BFF),
    accentWarm = Color(0xFFFF5EC4)
  )
}

enum class NowPlayingStyle(val title: String, val subtitle: String) {
  AURORA_MESH("Aurora Mesh", "Animated fluid album colors"),
  VINYL_SPIN("Vinyl Spin", "Rotating record & tonearm"),
  FULL_BLEED("Cinema Glow", "Immersive ambient artwork"),
  OLED_MINIMAL("OLED Pure", "Pitch-black minimal focus")
}

object MusicaAppearance {
  private const val PREFS_NAME = "musica_appearance_prefs"
  private const val KEY_THEME = "app_theme_id"
  private const val KEY_NP_STYLE = "now_playing_style"
  private const val KEY_WAVY_SEEK = "wavy_seekbar"
  private const val KEY_HAPTICS = "haptic_feedback"
  private const val KEY_KEEP_SCREEN = "keep_screen_on"

  var currentTheme by mutableStateOf(AppThemeId.MUSICA_NEON)
    private set
  var nowPlayingStyle by mutableStateOf(NowPlayingStyle.AURORA_MESH)
    private set
  var wavySeekbar by mutableStateOf(true)
    private set
  var hapticsEnabled by mutableStateOf(true)
    private set
  var keepScreenOnInPlayer by mutableStateOf(false)
    private set

  private var loaded = false

  fun load(context: Context) {
    if (loaded) return
    loaded = true
    val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val tName = sp.getString(KEY_THEME, AppThemeId.MUSICA_NEON.name)
    currentTheme = AppThemeId.entries.firstOrNull { it.name == tName } ?: AppThemeId.MUSICA_NEON
    val npName = sp.getString(KEY_NP_STYLE, NowPlayingStyle.AURORA_MESH.name)
    nowPlayingStyle = NowPlayingStyle.entries.firstOrNull { it.name == npName } ?: NowPlayingStyle.AURORA_MESH
    wavySeekbar = sp.getBoolean(KEY_WAVY_SEEK, true)
    hapticsEnabled = sp.getBoolean(KEY_HAPTICS, true)
    keepScreenOnInPlayer = sp.getBoolean(KEY_KEEP_SCREEN, false)
  }

  fun setTheme(context: Context, theme: AppThemeId) {
    currentTheme = theme
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit().putString(KEY_THEME, theme.name).apply()
  }

  fun setNowPlayingStyle(context: Context, style: NowPlayingStyle) {
    nowPlayingStyle = style
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit().putString(KEY_NP_STYLE, style.name).apply()
  }

  fun cycleNowPlayingStyle(context: Context): NowPlayingStyle {
    val entries = NowPlayingStyle.entries
    val next = entries[(nowPlayingStyle.ordinal + 1) % entries.size]
    setNowPlayingStyle(context, next)
    return next
  }

  fun setWavySeekbar(context: Context, enabled: Boolean) {
    wavySeekbar = enabled
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit().putBoolean(KEY_WAVY_SEEK, enabled).apply()
  }

  fun setHapticsEnabled(context: Context, enabled: Boolean) {
    hapticsEnabled = enabled
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit().putBoolean(KEY_HAPTICS, enabled).apply()
  }

  fun setKeepScreenOn(context: Context, enabled: Boolean) {
    keepScreenOnInPlayer = enabled
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit().putBoolean(KEY_KEEP_SCREEN, enabled).apply()
  }
}

object HackyColors {
  val Bg: Color get() = MusicaAppearance.currentTheme.bg
  val Surface: Color get() = MusicaAppearance.currentTheme.surface
  val SurfaceElevated: Color get() = MusicaAppearance.currentTheme.surfaceElevated
  val Border: Color get() = MusicaAppearance.currentTheme.border
  val TextPrimary: Color get() = MusicaAppearance.currentTheme.textPrimary
  val TextSecondary: Color get() = MusicaAppearance.currentTheme.textSecondary
  val Accent: Color get() = MusicaAppearance.currentTheme.accent
  val AccentWarm: Color get() = MusicaAppearance.currentTheme.accentWarm
  val SpotifyGreen = Color(0xFF1DB954)
}

data class DynamicArtPalette(
  val primary: Color = Color(0xFF2A1D3D),
  val secondary: Color = Color(0xFF1A2948),
  val accent: Color = Color(0xFFFF4D8D)
)

fun extractPaletteFromBitmap(bmp: Bitmap?): DynamicArtPalette {
  if (bmp == null || bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) {
    return DynamicArtPalette(
      primary = HackyColors.SurfaceElevated,
      secondary = HackyColors.Bg,
      accent = HackyColors.Accent
    )
  }
  return try {
    val stepX = max(1, bmp.width / 16)
    val stepY = max(1, bmp.height / 16)
    var bestSatScore = -1f
    var bestR = 80; var bestG = 52; var bestB = 128
    var secondSatScore = -1f
    var secR = 36; var secG = 66; var secB = 120
    var sumR = 0L; var sumG = 0L; var sumB = 0L; var cnt = 0L

    var y = 0
    while (y < bmp.height) {
      var x = 0
      while (x < bmp.width) {
        val px = bmp.getPixel(x, y)
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val b = px and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val lum = (r * 0.299f + g * 0.587f + b * 0.114f) / 255f
        val sat = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
        sumR += r; sumG += g; sumB += b; cnt++
        if (lum in 0.16f..0.84f) {
          val score = sat * 1.5f + (1f - abs(lum - 0.52f))
          if (score > bestSatScore) {
            if (abs(r - bestR) + abs(g - bestG) + abs(b - bestB) > 90) {
              secondSatScore = bestSatScore
              secR = bestR; secG = bestG; secB = bestB
            }
            bestSatScore = score
            bestR = r; bestG = g; bestB = b
          } else if (score > secondSatScore && (abs(r - bestR) + abs(g - bestG) + abs(b - bestB) > 95)) {
            secondSatScore = score
            secR = r; secG = g; secB = b
          }
        }
        x += stepX
      }
      y += stepY
    }
    val avgR = if (cnt > 0) (sumR / cnt).toInt() else bestR
    val avgG = if (cnt > 0) (sumG / cnt).toInt() else bestG
    val avgB = if (cnt > 0) (sumB / cnt).toInt() else bestB
    val primary = Color(
      red = (avgR * 0.55f + bestR * 0.45f).toInt().coerceIn(24, 155),
      green = (avgG * 0.55f + bestG * 0.45f).toInt().coerceIn(22, 150),
      blue = (avgB * 0.55f + bestB * 0.45f).toInt().coerceIn(30, 175)
    )
    val secondary = Color(
      red = (avgR * 0.40f + secR * 0.60f).toInt().coerceIn(18, 135),
      green = (avgG * 0.40f + secG * 0.60f).toInt().coerceIn(18, 135),
      blue = (avgB * 0.40f + secB * 0.60f).toInt().coerceIn(26, 160)
    )
    val accent = Color(
      red = max(bestR, 110).coerceAtMost(255),
      green = max(bestG, 95).coerceAtMost(255),
      blue = max(bestB, 120).coerceAtMost(255)
    )
    DynamicArtPalette(primary = primary, secondary = secondary, accent = accent)
  } catch (_: Exception) {
    DynamicArtPalette()
  }
}

@Composable
fun ArtworkBox(
  artworkUrl: String?,
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 12.dp,
  onBitmapLoaded: ((Bitmap?) -> Unit)? = null
) {
  val context = LocalContext.current
  var img by remember(artworkUrl) { mutableStateOf<ImageBitmap?>(null) }

  LaunchedEffect(artworkUrl) {
    val bmp = MusicPlayerController.loadArtworkBitmap(context, artworkUrl)
    img = bmp?.asImageBitmap()
    onBitmapLoaded?.invoke(bmp)
  }

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(cornerRadius))
      .background(
        Brush.linearGradient(
          listOf(HackyColors.SurfaceElevated, HackyColors.Surface)
        )
      ),
    contentAlignment = Alignment.Center
  ) {
    val loaded = img
    if (loaded != null) {
      Image(
        bitmap = loaded,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
      )
    } else {
      MusicNoteGlyph(color = HackyColors.TextSecondary, modifier = Modifier.size(26.dp))
    }
  }
}

fun formatTimeMs(ms: Long): String {
  val sec = (ms / 1000L).coerceAtLeast(0L)
  val h = sec / 3600L
  val m = (sec % 3600L) / 60L
  val s = sec % 60L
  return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}
