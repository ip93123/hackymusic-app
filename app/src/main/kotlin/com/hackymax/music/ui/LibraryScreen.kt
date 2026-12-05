package com.hackymax.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hackymax.music.model.MusicPlaylist
import com.hackymax.music.model.MusicTrack

@Composable
fun LibraryScreen(
  favorites: List<MusicTrack>,
  playlists: List<MusicPlaylist>,
  downloads: List<MusicTrack>,
  localTracks: List<MusicTrack>,
  currentTrackId: String?,
  hasActiveQueue: Boolean,
  downloadProgress: Map<String, Float>,
  onLoadPlaylistTracks: (String) -> List<MusicTrack>,
  onDeletePlaylist: (String) -> Unit,
  onPlayQueue: (List<MusicTrack>, Int) -> Unit,
  onPlayNext: (MusicTrack) -> Unit,
  onDownloadTrack: (MusicTrack) -> Unit,
  onRemoveDownload: (String) -> Unit,
  onOpenImportDialog: () -> Unit,
  onRescanLocal: () -> Unit
) {
  var selectedTab by remember { mutableIntStateOf(0) } // 0=Liked, 1=Playlists, 2=Downloads, 3=Local
  var openedPlaylist by remember { mutableStateOf<MusicPlaylist?>(null) }
  var pendingDeletePlaylist by remember { mutableStateOf<MusicPlaylist?>(null) }

  pendingDeletePlaylist?.let { pl ->
    AlertDialog(
      onDismissRequest = { pendingDeletePlaylist = null },
      containerColor = HackyColors.SurfaceElevated,
      title = {
        Text("Delete Playlist?", color = HackyColors.TextPrimary, fontWeight = FontWeight.Bold)
      },
      text = {
        Text(
          "Remove \"${pl.name}\" (${pl.trackCount} songs) from your Musica library?",
          color = HackyColors.TextSecondary,
          fontSize = 13.sp
        )
      },
      confirmButton = {
        Button(
          colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
          onClick = {
            onDeletePlaylist(pl.id)
            if (openedPlaylist?.id == pl.id) openedPlaylist = null
            pendingDeletePlaylist = null
          }
        ) {
          Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeletePlaylist = null }) {
          Text("Cancel", color = HackyColors.TextSecondary)
        }
      }
    )
  }

  if (openedPlaylist != null) {
    val pl = openedPlaylist!!
    val plTracks = remember(pl.id, playlists) { onLoadPlaylistTracks(pl.id) }
    Column(
      modifier = Modifier
        .fillMaxSize()
        .background(HackyColors.Bg)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(HackyColors.SurfaceElevated)
            .clickable { openedPlaylist = null }
            .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
          Text("Back", color = HackyColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(pl.name, color = HackyColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text("${pl.sourceLabel} • ${plTracks.size} tracks", color = HackyColors.TextSecondary, fontSize = 12.sp)
        }
      }
      if (plTracks.isNotEmpty()) {
        PlayShuffleBar(
          onPlayAll = { onPlayQueue(plTracks, 0) },
          onShuffle = { onPlayQueue(plTracks.shuffled(), 0) }
        )
      }
      LazyColumn(contentPadding = PaddingValues(bottom = 148.dp)) {
        itemsIndexed(plTracks, key = { i, t -> "pl_${i}_${t.id}" }) { idx, tr ->
          TrackListRow(
            track = tr,
            isCurrent = tr.id == currentTrackId,
            downloadProgress = downloadProgress[tr.id],
            onClick = { onPlayQueue(plTracks, idx) },
            onPlayNext = if (hasActiveQueue) ({ onPlayNext(tr) }) else null,
            onDownloadClick = { onDownloadTrack(tr) }
          )
        }
      }
    }
    return
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(HackyColors.Bg)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = "Library",
        color = HackyColors.TextPrimary,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.weight(1f)
      )
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(999.dp))
          .background(HackyColors.SurfaceElevated)
          .border(1.dp, HackyColors.Border, RoundedCornerShape(999.dp))
          .clickable { onOpenImportDialog() }
          .padding(horizontal = 12.dp, vertical = 7.dp)
      ) {
        Text("+ Import Playlist", color = HackyColors.SpotifyGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
      }
    }

    // Filter Pills
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      val tabs = listOf(
        "Liked (${favorites.size})",
        "Playlists (${playlists.size})",
        "Offline (${downloads.size})",
        "Local (${localTracks.size})"
      )
      tabs.forEachIndexed { idx, lbl ->
        val active = selectedTab == idx
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) Color.White else HackyColors.SurfaceElevated)
            .clickable { selectedTab = idx }
            .padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
          Text(
            text = lbl,
            color = if (active) Color(0xFF0A0B10) else HackyColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
          )
        }
      }
    }

    Spacer(Modifier.height(10.dp))

    when (selectedTab) {
      0 -> {
        if (favorites.isEmpty()) {
          EmptyLibraryNote("Tap the heart on any song to save it to Liked Songs.")
        } else {
          PlayShuffleBar(
            onPlayAll = { onPlayQueue(favorites, 0) },
            onShuffle = { onPlayQueue(favorites.shuffled(), 0) }
          )
          LazyColumn(contentPadding = PaddingValues(bottom = 148.dp)) {
            itemsIndexed(favorites, key = { i, t -> "fav_${i}_${t.id}" }) { idx, tr ->
              TrackListRow(
                track = tr,
                isCurrent = tr.id == currentTrackId,
                downloadProgress = downloadProgress[tr.id],
                onClick = { onPlayQueue(favorites, idx) },
                onPlayNext = if (hasActiveQueue) ({ onPlayNext(tr) }) else null,
                onDownloadClick = { onDownloadTrack(tr) }
              )
            }
          }
        }
      }
      1 -> {
        if (playlists.isEmpty()) {
          EmptyLibraryNote("No playlists yet. Tap '+ Import Playlist' to bring in any Spotify, Apple Music, or YouTube playlist!")
        } else {
          LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            items(playlists, key = { it.id }) { pl ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 6.dp)
                  .clip(RoundedCornerShape(14.dp))
                  .background(HackyColors.Surface)
                  .border(1.dp, HackyColors.Border, RoundedCornerShape(14.dp))
                  .clickable { openedPlaylist = pl }
                  .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                ArtworkBox(artworkUrl = pl.artworkUrl, cornerRadius = 10.dp, modifier = Modifier.size(54.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(pl.name, color = HackyColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text("${pl.sourceLabel} • ${pl.trackCount} songs", color = HackyColors.TextSecondary, fontSize = 12.sp)
                }
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { pendingDeletePlaylist = pl }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                  Text("Delete", color = Color(0xFFFF6B6B), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
              }
            }
            item { Spacer(Modifier.height(140.dp)) }
          }
        }
      }
      2 -> {
        if (downloads.isEmpty()) {
          EmptyLibraryNote("Offline Vault is empty. Download any track to play completely offline with cached synced lyrics.")
        } else {
          PlayShuffleBar(
            onPlayAll = { onPlayQueue(downloads, 0) },
            onShuffle = { onPlayQueue(downloads.shuffled(), 0) }
          )
          LazyColumn(contentPadding = PaddingValues(bottom = 148.dp)) {
            itemsIndexed(downloads, key = { i, t -> "dl_${i}_${t.id}" }) { idx, tr ->
              TrackListRow(
                track = tr,
                isCurrent = tr.id == currentTrackId,
                onClick = { onPlayQueue(downloads, idx) },
                onPlayNext = if (hasActiveQueue) ({ onPlayNext(tr) }) else null,
                onDownloadClick = { onRemoveDownload(tr.id) }
              )
            }
          }
        }
      }
      3 -> {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("${localTracks.size} audio files on device", color = HackyColors.TextSecondary, fontSize = 12.sp)
          Text(
            "Rescan",
            color = HackyColors.Accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { onRescanLocal() }
          )
        }
        if (localTracks.isEmpty()) {
          EmptyLibraryNote("No local audio files found yet. Grant audio permission or tap Rescan.")
        } else {
          PlayShuffleBar(
            onPlayAll = { onPlayQueue(localTracks, 0) },
            onShuffle = { onPlayQueue(localTracks.shuffled(), 0) }
          )
          LazyColumn(contentPadding = PaddingValues(bottom = 148.dp)) {
            itemsIndexed(localTracks, key = { i, t -> "loclib_${i}_${t.id}" }) { idx, tr ->
              TrackListRow(
                track = tr,
                isCurrent = tr.id == currentTrackId,
                onClick = { onPlayQueue(localTracks, idx) },
                onPlayNext = if (hasActiveQueue) ({ onPlayNext(tr) }) else null
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PlayShuffleBar(
  onPlayAll: () -> Unit,
  onShuffle: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Row(
      modifier = Modifier
        .weight(1f)
        .clip(RoundedCornerShape(12.dp))
        .background(HackyColors.Accent)
        .clickable(onClick = onPlayAll)
        .padding(vertical = 10.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically
    ) {
      PlayGlyph(color = Color(0xFF0A0B10), modifier = Modifier.size(14.dp))
      Spacer(Modifier.width(7.dp))
      Text("Play All", color = Color(0xFF0A0B10), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
    Row(
      modifier = Modifier
        .weight(1f)
        .clip(RoundedCornerShape(12.dp))
        .background(HackyColors.SurfaceElevated)
        .border(1.dp, HackyColors.Border, RoundedCornerShape(12.dp))
        .clickable(onClick = onShuffle)
        .padding(vertical = 10.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically
    ) {
      ShuffleGlyph(color = HackyColors.TextPrimary, modifier = Modifier.size(14.dp))
      Spacer(Modifier.width(7.dp))
      Text("Shuffle", color = HackyColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
private fun EmptyLibraryNote(text: String) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 24.dp, vertical = 42.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(text = text, color = HackyColors.TextSecondary, fontSize = 13.sp)
  }
}
