package com.hackymax.music.ui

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
import kotlin.math.max
import kotlin.math.min

object HackyColors {
  val Bg = Color(0xFF090A0F)
  val Surface = Color(0xFF13151E)
  val SurfaceElevated = Color(0xFF1B1E2B)
  val Border = Color(0xFF272B3B)
  val TextPrimary = Color(0xFFF6F7FB)
  val TextSecondary = Color(0xFF9EA4B8)
  val Accent = Color(0xFFFF3B7F)
  val AccentWarm = Color(0xFFB52BFF)
  val SpotifyGreen = Color(0xFF1DB954)
}

data class DynamicArtPalette(
  val primary: Color = Color(0xFF283A5E),
  val accent: Color = Color(0xFF63B3FF)
)

fun extractPaletteFromBitmap(bmp: Bitmap?): DynamicArtPalette {
  if (bmp == null || bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) {
    return DynamicArtPalette()
  }
  return try {
    val stepX = max(1, bmp.width / 16)
    val stepY = max(1, bmp.height / 16)
    var bestSatScore = -1f
    var bestR = 45
    var bestG = 68
    var bestB = 110
    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    var cnt = 0L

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
        if (lum in 0.18f..0.82f) {
          val score = sat * 1.4f + (1f - kotlin.math.abs(lum - 0.5f))
          if (score > bestSatScore) {
            bestSatScore = score
            bestR = r; bestG = g; bestB = b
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
      red = (avgR * 0.65f + bestR * 0.35f).toInt().coerceIn(22, 130),
      green = (avgG * 0.65f + bestG * 0.35f).toInt().coerceIn(22, 130),
      blue = (avgB * 0.65f + bestB * 0.35f).toInt().coerceIn(28, 150)
    )
    val accent = Color(
      red = max(bestR, 95).coerceAtMost(255),
      green = max(bestG, 95).coerceAtMost(255),
      blue = max(bestB, 110).coerceAtMost(255)
    )
    DynamicArtPalette(primary = primary, accent = accent)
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
          listOf(Color(0xFF1F2436), Color(0xFF12141E))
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
      MusicNoteGlyph(color = Color(0xFF6E7690), modifier = Modifier.size(26.dp))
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
