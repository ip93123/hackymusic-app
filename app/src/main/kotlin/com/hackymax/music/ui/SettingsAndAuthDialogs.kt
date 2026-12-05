package com.hackymax.music.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.alpha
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
import com.hackymax.music.network.YtMusicClient
import kotlinx.coroutines.delay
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
          "Paste any public Spotify, Apple Music, or YouTube Music playlist, album, or track URL. Musica matches clean studio audio automatically.",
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
  val scope = rememberCoroutineScope()
  val alreadySignedIn = remember { YtMusicClient.isSignedIn() }
  var isConnectingAccount by remember { mutableStateOf(false) }
  var didFinish by remember { mutableStateOf(false) }

  fun completeSignIn() {
    if (didFinish) return
    didFinish = true
    isConnectingAccount = true
    CookieManager.getInstance().flush()
    scope.launch {
      delay(450)
      CookieManager.getInstance().flush()
      onSignInChanged()
      onClose()
    }
  }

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
      Column(modifier = Modifier.weight(1f)) {
        Text("Musica Account Sync", color = HackyColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Sign in with Google to sync mixes & play history", color = HackyColors.TextSecondary, fontSize = 11.sp)
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (alreadySignedIn) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .background(Color(0xFF3A1D24))
              .clickable {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies {
                  cm.flush()
                  onSignInChanged()
                  onClose()
                }
              }
              .padding(horizontal = 12.dp, vertical = 7.dp)
          ) {
            Text("Sign out", color = Color(0xFFFF8585), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
          }
          Spacer(Modifier.width(8.dp))
        }
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(HackyColors.SurfaceElevated)
            .border(1.dp, HackyColors.Border, RoundedCornerShape(999.dp))
            .clickable {
              CookieManager.getInstance().flush()
              onSignInChanged()
              onClose()
            }
            .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
          Text("Close", color = HackyColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    }

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f)
    ) {
      AndroidView(
        modifier = Modifier
          .fillMaxSize()
          .alpha(if (isConnectingAccount) 0f else 1f),
        factory = { ctx ->
          WebView(ctx).apply {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)
            settings.apply {
              javaScriptEnabled = true
              domStorageEnabled = true
              @Suppress("DEPRECATION")
              databaseEnabled = true
              javaScriptCanOpenWindowsAutomatically = true
              setSupportMultipleWindows(false)
              // Clean Firefox Mobile UA avoids Google's Chromium-WebView X-Requested-With / Sec-CH-UA block
              userAgentString = "Mozilla/5.0 (Android 14; Mobile; rv:136.0) Gecko/136.0 Firefox/136.0"
            }
            webViewClient = object : WebViewClient() {
              private fun isPostLoginRedirect(url: String?): Boolean {
                if (url.isNullOrBlank()) return false
                val u = url.lowercase()
                return u.startsWith("https://music.youtube.com") ||
                  u.startsWith("https://m.youtube.com") ||
                  (u.startsWith("https://www.youtube.com") && !u.contains("signin"))
              }

              override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url?.toString() ?: return false
                if (isPostLoginRedirect(u)) {
                  isConnectingAccount = true
                  CookieManager.getInstance().flush()
                  if (YtMusicClient.isSignedIn()) {
                    view?.stopLoading()
                    completeSignIn()
                    return true
                  }
                }
                return false
              }

              override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (isPostLoginRedirect(url)) {
                  isConnectingAccount = true
                  CookieManager.getInstance().flush()
                  if (YtMusicClient.isSignedIn()) {
                    view?.stopLoading()
                    completeSignIn()
                  }
                }
              }

              override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                CookieManager.getInstance().flush()
                if (isPostLoginRedirect(url) || YtMusicClient.isSignedIn()) {
                  if (isPostLoginRedirect(url) || !alreadySignedIn) {
                    view?.stopLoading()
                    completeSignIn()
                  }
                }
              }
            }
            loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F&hl=en")
          }
        }
      )

      if (isConnectingAccount) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .background(HackyColors.Bg),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          CircularProgressIndicator(color = HackyColors.Accent, strokeWidth = 3.dp)
          Spacer(Modifier.height(14.dp))
          Text("Connecting your Musica account...", color = HackyColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
          Spacer(Modifier.height(4.dp))
          Text("Syncing mixes & play history", color = HackyColors.TextSecondary, fontSize = 12.sp)
        }
      }
    }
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
      Text("Musica v${release.versionName} Available", color = HackyColors.TextPrimary, fontWeight = FontWeight.Bold)
    },
    text = {
      Column {
        Text(
          release.releaseNotes.ifBlank { "A newer version of Musica is ready to install." },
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
        Text(if (isDownloading) "Downloading..." else "Update Now", color = Color.White, fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(enabled = !isDownloading, onClick = onDismiss) {
        Text("Later", color = HackyColors.TextSecondary)
      }
    }
  )
}
