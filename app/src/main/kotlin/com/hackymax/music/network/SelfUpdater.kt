package com.hackymax.music.network

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.hackymax.music.model.UpdateReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object SelfUpdater {
  private const val RELEASES_API = "https://api.github.com/repos/ip93123/hackymusic-app/releases/latest"

  suspend fun checkForUpdate(currentVersion: String): UpdateReleaseInfo? = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    try {
      conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 5000
        readTimeout = 6000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "HackyMusic/$currentVersion")
      }
      if (conn.responseCode != 200) return@withContext null
      val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
      val tag = json.optString("tag_name", "").removePrefix("v").trim()
      if (tag.isBlank() || !isNewerVersion(tag, currentVersion)) return@withContext null
      val assets = json.optJSONArray("assets") ?: return@withContext null
      var apkUrl: String? = null
      for (i in 0 until assets.length()) {
        val a = assets.optJSONObject(i) ?: continue
        val u = a.optString("browser_download_url", "")
        if (u.endsWith(".apk", ignoreCase = true)) {
          apkUrl = u
          break
        }
      }
      if (apkUrl.isNullOrBlank()) return@withContext null
      UpdateReleaseInfo(
        versionName = tag,
        downloadUrl = apkUrl,
        releaseNotes = json.optString("body", "").take(600)
      )
    } catch (_: Exception) {
      null
    } finally {
      conn?.disconnect()
    }
  }

  suspend fun downloadAndInstall(
    context: Context,
    apkUrl: String,
    onProgress: (Float) -> Unit
  ): Boolean = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }
    val apkFile = File(dir, "HackyMusic-update.apk")
    var conn: HttpURLConnection? = null
    try {
      conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10_000
        readTimeout = 15_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "HackyMusic-Updater")
      }
      if (conn.responseCode !in 200..299) return@withContext false
      val total = conn.contentLengthLong
      var readTotal = 0L
      FileOutputStream(apkFile).use { fos ->
        val buf = ByteArray(16384)
        conn.inputStream.use { inp ->
          while (true) {
            val n = inp.read(buf)
            if (n <= 0) break
            fos.write(buf, 0, n)
            readTotal += n
            if (total > 0L) onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
          }
        }
      }
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
      val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(installIntent)
      true
    } catch (_: Exception) {
      false
    } finally {
      conn?.disconnect()
    }
  }

  private fun isNewerVersion(remote: String, local: String): Boolean {
    val r = remote.split('.').map { it.toIntOrNull() ?: 0 }
    val l = local.split('.').map { it.toIntOrNull() ?: 0 }
    val max = maxOf(r.size, l.size)
    for (i in 0 until max) {
      val rv = r.getOrElse(i) { 0 }
      val lv = l.getOrElse(i) { 0 }
      if (rv != lv) return rv > lv
    }
    return false
  }
}
