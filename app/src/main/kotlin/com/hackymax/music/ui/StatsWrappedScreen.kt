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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.WrappedStats

@Composable
fun StatsWrappedScreen(
  loadStats: (daysBack: Int?, label: String) -> WrappedStats,
  currentTrackId: String?,
  onPlayQueue: (List<MusicTrack>, Int) -> Unit
) {
  var selectedRange by remember { mutableIntStateOf(0) } // 0=Week, 1=Month, 2=All Time
  val stats = remember(selectedRange) {
    when (selectedRange) {
      0 -> loadStats(7, "This Week")
      1 -> loadStats(30, "This Month")
      else -> loadStats(null, "All Time")
    }
  }
  val totalMinutes = (stats.totalListenMs / 60_000L).coerceAtLeast(0L)
  val peakHourText = remember(stats.peakHour) {
    val h = stats.peakHour
    val ampm = if (h < 12) "AM" else "PM"
    val h12 = if (h % 12 == 0) 12 else h % 12
    val vibe = when (h) {
      in 5..11 -> "Morning Listener"
      in 12..17 -> "Afternoon Grinder"
      in 18..21 -> "Evening Chiller"
      else -> "Night Owl"
    }
    "$h12 $ampm • $vibe"
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(HackyColors.Bg),
    contentPadding = PaddingValues(bottom = 148.dp)
  ) {
    item {
      Text(
        text = "HackyMusic Wrapped",
        color = HackyColors.TextPrimary,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 10.dp)
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        listOf("This Week", "This Month", "All Time").forEachIndexed { idx, label ->
          val active = selectedRange == idx
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .background(if (active) Color.White else HackyColors.SurfaceElevated)
              .clickable { selectedRange = idx }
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
      }
      Spacer(Modifier.height(14.dp))
    }

    // Hero Wrapped Summary Card
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp)
          .clip(RoundedCornerShape(22.dp))
          .background(
            Brush.linearGradient(
              listOf(Color(0xFF2B4C8C), Color(0xFF5D2A7D), Color(0xFF1A1E2E))
            )
          )
          .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
          .padding(20.dp)
      ) {
        Column {
          Text(stats.rangeLabel.uppercase(), color = Color(0xFFC5D8FF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
          Spacer(Modifier.height(6.dp))
          Text("$totalMinutes min", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
          Text("total listening time • ${stats.totalPlays} plays", color = Color(0xFFDDE5FA), fontSize = 13.sp)
          Spacer(Modifier.height(16.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            StatBadge("Tracks", "${stats.uniqueTracks}")
            StatBadge("Artists", "${stats.uniqueArtists}")
            StatBadge("Peak Time", peakHourText)
          }
        }
      }
      Spacer(Modifier.height(18.dp))
    }

    // Top Artists
    if (stats.topArtists.isNotEmpty()) {
      item {
        SectionHeader(title = "Top Artists", subtitle = "Most played in ${stats.rangeLabel.lowercase()}")
        val maxPlays = stats.topArtists.maxOf { it.playCount }.coerceAtLeast(1)
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(HackyColors.Surface)
            .border(1.dp, HackyColors.Border, RoundedCornerShape(16.dp))
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          stats.topArtists.forEachIndexed { idx, a ->
            val frac = (a.playCount.toFloat() / maxPlays.toFloat()).coerceIn(0.08f, 1f)
            Column {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Text("${idx + 1}. ${a.artist}", color = HackyColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${a.playCount} plays • ${a.listenMs / 60_000L}m", color = HackyColors.TextSecondary, fontSize = 11.sp)
              }
              Spacer(Modifier.height(5.dp))
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(6.dp)
                  .clip(RoundedCornerShape(999.dp))
                  .background(HackyColors.SurfaceElevated)
              ) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.horizontalGradient(listOf(HackyColors.Accent, HackyColors.AccentWarm)))
                )
              }
            }
          }
        }
        Spacer(Modifier.height(18.dp))
      }
    }

    // Top Tracks
    if (stats.topTracks.isNotEmpty()) {
      item {
        SectionHeader(title = "Top Songs", subtitle = "Tap any song to play your Top Songs queue")
      }
      val topList = stats.topTracks.map { it.track }
      itemsIndexed(stats.topTracks, key = { i, ts -> "top_${i}_${ts.track.id}" }) { idx, ts ->
        TrackListRow(
          track = ts.track.copy(artist = "${ts.track.artist} • ${ts.playCount} plays"),
          isCurrent = ts.track.id == currentTrackId,
          onClick = { onPlayQueue(topList, idx) }
        )
      }
    } else {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(28.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            "Listen to songs for 20+ seconds to build your personal HackyMusic Wrapped stats!",
            color = HackyColors.TextSecondary,
            fontSize = 13.sp
          )
        }
      }
    }
  }
}

@Composable
private fun StatBadge(label: String, value: String) {
  Column {
    Text(label, color = Color(0xFFB5C3E6), fontSize = 11.sp)
    Text(value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
  }
}
