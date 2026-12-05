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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.network.YtMusicClient
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
  localTracks: List<MusicTrack>,
  currentTrackId: String?,
  downloadProgress: Map<String, Float>,
  onPlayQueue: (List<MusicTrack>, Int) -> Unit,
  onDownloadTrack: (MusicTrack) -> Unit,
  onImportLink: (String) -> Unit
) {
  val scope = rememberCoroutineScope()
  var query by remember { mutableStateOf("") }
  var selectedTab by remember { mutableIntStateOf(0) } // 0=YT Music, 1=Local
  var ytResults by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
  var isSearching by remember { mutableStateOf(false) }

  fun runSearch() {
    val q = query.trim()
    if (q.isBlank()) return
    if (q.startsWith("http://") || q.startsWith("https://") || q.contains("spotify.com") || q.contains("music.apple.com")) {
      onImportLink(q)
      return
    }
    if (selectedTab == 0) {
      scope.launch {
        isSearching = true
        ytResults = YtMusicClient.searchSongs(q, limit = 28)
        isSearching = false
      }
    }
  }

  val filteredLocal = remember(query, localTracks) {
    val q = query.trim().lowercase()
    if (q.isBlank()) localTracks else localTracks.filter {
      it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(HackyColors.Bg)
  ) {
    Text(
      text = "Search",
      color = HackyColors.TextPrimary,
      fontSize = 24.sp,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 10.dp)
    )

    // Search Input Pill
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(HackyColors.SurfaceElevated)
        .border(1.dp, HackyColors.Border, RoundedCornerShape(14.dp))
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      SearchGlyph(color = HackyColors.TextSecondary, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(10.dp))
      Box(modifier = Modifier.weight(1f)) {
        if (query.isEmpty()) {
          Text(
            "Songs, artists, or paste Spotify/YT link...",
            color = HackyColors.TextSecondary,
            fontSize = 14.sp
          )
        }
        BasicTextField(
          value = query,
          onValueChange = { query = it },
          singleLine = true,
          textStyle = TextStyle(color = HackyColors.TextPrimary, fontSize = 14.sp),
          cursorBrush = SolidColor(HackyColors.Accent),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions = KeyboardActions(onSearch = { runSearch() }),
          modifier = Modifier.fillMaxWidth()
        )
      }
      if (query.isNotEmpty()) {
        Spacer(Modifier.width(8.dp))
        Box(
          modifier = Modifier
            .size(22.dp)
            .clickable {
              query = ""
              ytResults = emptyList()
            },
          contentAlignment = Alignment.Center
        ) {
          CloseGlyph(color = HackyColors.TextSecondary, modifier = Modifier.size(14.dp))
        }
      }
    }

    Spacer(Modifier.height(10.dp))

    // Source Filter Pills
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      listOf("YouTube Music", "On Phone (${localTracks.size})").forEachIndexed { idx, label ->
        val active = selectedTab == idx
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) Color.White else HackyColors.SurfaceElevated)
            .clickable {
              selectedTab = idx
              if (idx == 0 && query.isNotBlank() && ytResults.isEmpty()) runSearch()
            }
            .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
          Text(
            text = label,
            color = if (active) Color(0xFF0A0B10) else HackyColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
          )
        }
      }
      if (query.isNotBlank() && selectedTab == 0) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(HackyColors.Accent)
            .clickable { runSearch() }
            .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
          Text("Go", color = Color(0xFF0A0B10), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
      }
    }

    Spacer(Modifier.height(8.dp))

    if (selectedTab == 0) {
      if (isSearching) {
        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = HackyColors.Accent, strokeWidth = 2.5.dp)
        }
      } else if (ytResults.isEmpty()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
          Text("Quick Searches", color = HackyColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
          Spacer(Modifier.height(10.dp))
          val chips = listOf("The Weeknd", "Juice WRLD", "Slowed Reverb", "Sinhala Hits", "Lofi Chill", "Phonk")
          chips.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
              row.forEach { term ->
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(HackyColors.Surface)
                    .border(1.dp, HackyColors.Border, RoundedCornerShape(12.dp))
                    .clickable {
                      query = term
                      runSearch()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                  Text(term, color = HackyColors.TextPrimary, fontSize = 12.sp)
                }
              }
            }
          }
        }
      } else {
        LazyColumn(contentPadding = PaddingValues(bottom = 148.dp)) {
          itemsIndexed(ytResults, key = { i, t -> "yt_${i}_${t.id}" }) { idx, tr ->
            TrackListRow(
              track = tr,
              isCurrent = tr.id == currentTrackId,
              downloadProgress = downloadProgress[tr.id],
              onClick = { onPlayQueue(ytResults, idx) },
              onDownloadClick = { onDownloadTrack(tr) }
            )
          }
        }
      }
    } else {
      LazyColumn(contentPadding = PaddingValues(bottom = 148.dp)) {
        itemsIndexed(filteredLocal, key = { i, t -> "loc_${i}_${t.id}" }) { idx, tr ->
          TrackListRow(
            track = tr,
            isCurrent = tr.id == currentTrackId,
            onClick = { onPlayQueue(filteredLocal, idx) }
          )
        }
      }
    }
  }
}
