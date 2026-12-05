package com.hackymax.music.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.hackymax.music.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hackymax.music.model.HomeShelf
import com.hackymax.music.model.MixPreset
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.network.YtMusicClient

@Composable
fun HomeScreen(
  shelves: List<HomeShelf>,
  recentTracks: List<MusicTrack>,
  localTracks: List<MusicTrack>,
  isLoadingHome: Boolean,
  isSignedIn: Boolean,
  hasAudioPermission: Boolean,
  onPlayQueue: (List<MusicTrack>, Int) -> Unit,
  onOpenMix: (MixPreset) -> Unit,
  onOpenImportDialog: () -> Unit,
  onOpenSignIn: () -> Unit,
  onOpenAppearance: () -> Unit,
  onRequestAudioPermission: () -> Unit,
  onRefreshHome: () -> Unit
) {
  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(HackyColors.Bg),
    contentPadding = PaddingValues(bottom = 148.dp)
  ) {
    // Top Brand Header
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Image(
          painter = painterResource(id = R.drawable.musica_logo),
          contentDescription = "Musica",
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Musica",
            color = HackyColors.TextPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.ExtraBold
          )
          val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
          val greeting = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late night vibes"
          }
          Text(
            text = if (isSignedIn) "$greeting • Synced" else "$greeting • Ad-Free",
            color = HackyColors.TextSecondary,
            fontSize = 11.sp
          )
        }
        Box(
          modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(HackyColors.SurfaceElevated)
            .border(1.dp, HackyColors.Border, CircleShape)
            .clickable { onOpenAppearance() },
          contentAlignment = Alignment.Center
        ) {
          PaletteGlyph(color = HackyColors.Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(HackyColors.SurfaceElevated)
            .border(1.dp, HackyColors.Border, RoundedCornerShape(999.dp))
            .clickable { onOpenImportDialog() }
            .padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
          Text("Import", color = HackyColors.SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(7.dp))
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (isSignedIn) HackyColors.Accent.copy(alpha = 0.18f) else HackyColors.SurfaceElevated)
            .border(1.dp, if (isSignedIn) HackyColors.Accent else HackyColors.Border, RoundedCornerShape(999.dp))
            .clickable { onOpenSignIn() }
            .padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
          Text(
            text = if (isSignedIn) "Synced" else "Sign in",
            color = if (isSignedIn) HackyColors.Accent else HackyColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
          )
        }
      }
    }

    // Daily, Mood & Era Mixes Carousel
    item {
      SectionHeader(title = "Daily, Mood & Era Mixes", subtitle = "Curated mixes built for your vibe")
      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        items(YtMusicClient.mixPresets, key = { it.id }) { mix ->
          val baseColor = Color(mix.accentHex)
          Box(
            modifier = Modifier
              .width(164.dp)
              .height(104.dp)
              .clip(RoundedCornerShape(18.dp))
              .background(
                Brush.linearGradient(
                  listOf(baseColor.copy(alpha = 0.45f), HackyColors.SurfaceElevated)
                )
              )
              .border(1.dp, baseColor.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
              .clickable { onOpenMix(mix) }
              .padding(14.dp)
          ) {
            Column(
              modifier = Modifier.fillMaxSize(),
              verticalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = mix.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Text(
                text = mix.subtitle,
                color = Color(0xFFD5D9E6),
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
      }
      Spacer(Modifier.height(18.dp))
    }

    // Recently Played Shelf
    if (recentTracks.isNotEmpty()) {
      item {
        SectionHeader(title = "Recently Played", subtitle = "Jump right back in")
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          itemsIndexed(recentTracks, key = { idx, t -> "rec_${idx}_${t.id}" }) { idx, tr ->
            TrackSquareCard(track = tr) { onPlayQueue(recentTracks, idx) }
          }
        }
        Spacer(Modifier.height(18.dp))
      }
    }

    // Local Phone Music Quick Shelf
    item {
      if (!hasAudioPermission) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(HackyColors.Surface)
            .border(1.dp, HackyColors.Border, RoundedCornerShape(16.dp))
            .clickable { onRequestAudioPermission() }
            .padding(14.dp)
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1F2B3F)),
              contentAlignment = Alignment.Center
            ) {
              MusicNoteGlyph(color = HackyColors.Accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text("Play music already on your phone", color = HackyColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
              Text("Tap to scan MP3, FLAC, Opus, WAV & M4A files", color = HackyColors.TextSecondary, fontSize = 12.sp)
            }
          }
        }
        Spacer(Modifier.height(14.dp))
      } else if (localTracks.isNotEmpty()) {
        SectionHeader(title = "On Your Phone", subtitle = "${localTracks.size} local tracks")
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          itemsIndexed(localTracks.take(15), key = { idx, t -> "loc_${idx}_${t.id}" }) { idx, tr ->
            TrackSquareCard(track = tr) { onPlayQueue(localTracks, idx) }
          }
        }
        Spacer(Modifier.height(18.dp))
      }
    }

    // YouTube Music Dynamic Home Shelves
    if (isLoadingHome && shelves.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
          contentAlignment = Alignment.Center
        ) {
          CircularProgressIndicator(color = HackyColors.Accent, strokeWidth = 2.5.dp)
        }
      }
    } else if (shelves.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(HackyColors.Surface)
            .clickable { onRefreshHome() }
            .padding(18.dp),
          contentAlignment = Alignment.Center
        ) {
          Text("Tap to refresh YouTube Music Home", color = HackyColors.TextSecondary, fontSize = 13.sp)
        }
      }
    } else {
      items(shelves, key = { it.id }) { shelf ->
        SectionHeader(title = shelf.title, subtitle = shelf.subtitle)
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          itemsIndexed(shelf.tracks, key = { idx, t -> "${shelf.id}_${idx}_${t.id}" }) { idx, tr ->
            TrackSquareCard(track = tr) { onPlayQueue(shelf.tracks, idx) }
          }
        }
        Spacer(Modifier.height(18.dp))
      }
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
          contentAlignment = Alignment.Center
        ) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .background(HackyColors.SurfaceElevated)
              .border(1.dp, HackyColors.Border, RoundedCornerShape(999.dp))
              .clickable { onRefreshHome() }
              .padding(horizontal = 16.dp, vertical = 8.dp)
          ) {
            Text(
              text = if (isLoadingHome) "Refreshing feed..." else "Refresh Recommendations",
              color = HackyColors.TextSecondary,
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold
            )
          }
        }
      }
    }
  }
}

@Composable
fun SectionHeader(title: String, subtitle: String = "") {
  Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
    Text(
      text = title,
      color = HackyColors.TextPrimary,
      fontSize = 18.sp,
      fontWeight = FontWeight.Bold
    )
    if (subtitle.isNotBlank()) {
      Text(
        text = subtitle,
        color = HackyColors.TextSecondary,
        fontSize = 12.sp
      )
    }
  }
}

@Composable
fun TrackSquareCard(
  track: MusicTrack,
  onClick: () -> Unit
) {
  Column(
    modifier = Modifier
      .width(138.dp)
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onClick)
  ) {
    ArtworkBox(
      artworkUrl = track.bestArtworkUrl,
      cornerRadius = 14.dp,
      modifier = Modifier.size(138.dp)
    )
    Spacer(Modifier.height(7.dp))
    Text(
      text = track.title,
      color = HackyColors.TextPrimary,
      fontSize = 13.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    Text(
      text = track.artist,
      color = HackyColors.TextSecondary,
      fontSize = 11.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
fun TrackListRow(
  track: MusicTrack,
  isCurrent: Boolean = false,
  downloadProgress: Float? = null,
  onClick: () -> Unit,
  onPlayNext: (() -> Unit)? = null,
  onDownloadClick: (() -> Unit)? = null
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .background(if (isCurrent) HackyColors.Accent.copy(alpha = 0.14f) else Color.Transparent)
      .padding(horizontal = 16.dp, vertical = 9.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    ArtworkBox(
      artworkUrl = track.bestArtworkUrl,
      cornerRadius = 10.dp,
      modifier = Modifier.size(50.dp)
    )
    Spacer(Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = track.title,
        color = if (isCurrent) HackyColors.Accent else HackyColors.TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      val badge = when {
        track.isOfflineDownloaded -> "Offline • "
        track.isLocal -> "Local • "
        else -> ""
      }
      val durStr = if (track.durationMs > 0L) " • ${formatTimeMs(track.durationMs)}" else ""
      Text(
        text = "$badge${track.artist}$durStr",
        color = HackyColors.TextSecondary,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
    if (onPlayNext != null && !isCurrent) {
      Spacer(Modifier.width(6.dp))
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .background(HackyColors.SurfaceElevated)
          .border(1.dp, HackyColors.Border, RoundedCornerShape(8.dp))
          .clickable(onClick = onPlayNext)
          .padding(horizontal = 7.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
      ) {
        Text("+Next", color = HackyColors.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
      }
    }
    if (onDownloadClick != null && !track.isLocal) {
      Spacer(Modifier.width(8.dp))
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(CircleShape)
          .clickable(onClick = onDownloadClick),
        contentAlignment = Alignment.Center
      ) {
        if (downloadProgress != null) {
          CircularProgressIndicator(
            progress = { downloadProgress },
            color = HackyColors.Accent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(20.dp)
          )
        } else {
          DownloadGlyph(
            done = track.isOfflineDownloaded,
            color = if (track.isOfflineDownloaded) HackyColors.SpotifyGreen else HackyColors.TextSecondary,
            modifier = Modifier.size(18.dp)
          )
        }
      }
    }
  }
}
