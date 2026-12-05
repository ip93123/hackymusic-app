package com.hackymax.music.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.UpdateReleaseInfo
import com.hackymax.music.network.ImportProgress
import com.hackymax.music.network.SelfUpdater
import com.hackymax.music.network.SpotifyImporter
import kotlinx.coroutines.launch

@Composable
fun ImportPlaylistDialog(
  initialUrl: String = "",
  onDismiss: () -> Unit,
  onImported: (tracks: List<MusicTrack>) -> Unit
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var urlText by remember { mutableStateOf(initialUrl) }
  var isImporting by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf<ImportProgress?>(null) }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = { if (!isImporting) onDismiss() },
    containerColor = HackyColors.SurfaceElevated,
    title = {
      Text("Import Spotify / Apple / YouTube", color = HackyColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    },
    text = {
      Column {
        Text(
          "Paste any public Spotify, Apple Music, or YouTube Music playlist, album, or track URL. HackyMusic matches clean studio audio automatically.",
          color = HackyColors.TextSecondary,
          fontSize = 12.sp
        )
        Spacer(Modifier.height(12.dp))
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(HackyColors.Surface)
            .border(1.dp, HackyColors.Border, RoundedCornerShape(12.dp))
            .padding(12.dp)
        ) {
          if (urlText.isEmpty()) {
            Text("https://open.spotify.com/playlist/...", color = HackyColors.TextSecondary, fontSize = 13.sp)
          }
          BasicTextField(
            value = urlText,
            onValueChange = { urlText = it; errorText = null },
            singleLine = true,
            textStyle = TextStyle(color = HackyColors.TextPrimary, fontSize = 13.sp),
            cursorBrush = SolidColor(HackyColors.SpotifyGreen),
            modifier = Modifier.fillMaxWidth()
          )
        }
        progress?.let { p ->
          Spacer(Modifier.height(12.dp))
          Text(p.statusText, color = HackyColors.Accent, fontSize = 12.sp)
          Spacer(Modifier.height(6.dp))
          if (p.totalCount > 0) {
            LinearProgressIndicator(
              progress = { (p.matchedCount.toFloat() / p.totalCount.toFloat()).coerceIn(0f, 1f) },
              color = HackyColors.SpotifyGreen,
              trackColor = HackyColors.Surface,
              modifier = Modifier.fillMaxWidth()
            )
          } else {
            LinearProgressIndicator(
              color = HackyColors.SpotifyGreen,
              trackColor = HackyColors.Surface,
              modifier = Modifier.fillMaxWidth()
            )
          }
        }
        errorText?.let { err ->
          Spacer(Modifier.height(10.dp))
          Text(err, color = Color(0xFFFF6B6B), fontSize = 12.sp)
        }
      }
    },
    confirmButton = {
      Button(
        enabled = !isImporting && urlText.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = HackyColors.SpotifyGreen),
        onClick = {
          isImporting = true
          errorText = null
          scope.launch {
            val res = SpotifyImporter.importFromUrl(context, urlText) { p -> progress = p }
            isImporting = false
            if (res.error != null || res.tracks.isEmpty()) {
              errorText = res.error ?: "No tracks imported"
            } else {
              onImported(res.tracks)
              onDismiss()
            }
          }
        }
      ) {
        Text(if (isImporting) "Matching..." else "Import & Play", color = Color(0xFF0A0B10), fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(enabled = !isImporting, onClick = onDismiss) {
        Text("Cancel", color = HackyColors.TextSecondary)
      }
    }
  )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YtMusicSignInOverlay(
  onClose: () -> Unit,
  onSignInChanged: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(HackyColors.Bg)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(HackyColors.Surface)
        .padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column {
        Text("YouTube Music Sign-In", color = HackyColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Syncs personalized mixes & play counts (PC + Phone)", color = HackyColors.TextSecondary, fontSize = 11.sp)
      }
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(999.dp))
          .background(HackyColors.Accent)
          .clickable {
            CookieManager.getInstance().flush()
            onSignInChanged()
            onClose()
          }
          .padding(horizontal = 14.dp, vertical = 7.dp)
      ) {
        Text("Done", color = Color(0xFF0A0B10), fontSize = 12.sp, fontWeight = FontWeight.Bold)
      }
    }

    AndroidView(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f),
      factory = { ctx ->
        WebView(ctx).apply {
          val cm = CookieManager.getInstance()
          cm.setAcceptCookie(true)
          cm.setAcceptThirdPartyCookies(this, true)
          settings.javaScriptEnabled = true
          settings.domStorageEnabled = true
          settings.userAgentString = (settings.userAgentString ?: "")
            .replace("; wv)", ")")
            .replace("Version/4.0 ", "")
          webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              CookieManager.getInstance().flush()
              if (url != null && url.startsWith("https://music.youtube.com")) {
                onSignInChanged()
              }
            }
          }
          loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F")
        }
      }
    )
  }
}

@Composable
fun SelfUpdateDialog(
  release: UpdateReleaseInfo,
  onDismiss: () -> Unit
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var isDownloading by remember { mutableStateOf(false) }
  var pct by remember { mutableFloatStateOf(0f) }

  AlertDialog(
    onDismissRequest = { if (!isDownloading) onDismiss() },
    containerColor = HackyColors.SurfaceElevated,
    title = {
      Text("HackyMusic v${release.versionName} Available", color = HackyColors.TextPrimary, fontWeight = FontWeight.Bold)
    },
    text = {
      Column {
        Text(
          release.releaseNotes.ifBlank { "A newer version of HackyMusic is ready to install." },
          color = HackyColors.TextSecondary,
          fontSize = 13.sp
        )
        if (isDownloading) {
          Spacer(Modifier.height(12.dp))
          LinearProgressIndicator(
            progress = { pct },
            color = HackyColors.Accent,
            trackColor = HackyColors.Surface,
            modifier = Modifier.fillMaxWidth()
          )
        }
      }
    },
    confirmButton = {
      Button(
        enabled = !isDownloading,
        colors = ButtonDefaults.buttonColors(containerColor = HackyColors.Accent),
        onClick = {
          isDownloading = true
          scope.launch {
            SelfUpdater.downloadAndInstall(context, release.downloadUrl) { pct = it }
            isDownloading = false
          }
        }
      ) {
        Text(if (isDownloading) "Downloading..." else "Update Now", color = Color(0xFF0A0B10), fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(enabled = !isDownloading, onClick = onDismiss) {
        Text("Later", color = HackyColors.TextSecondary)
      }
    }
  )
}
