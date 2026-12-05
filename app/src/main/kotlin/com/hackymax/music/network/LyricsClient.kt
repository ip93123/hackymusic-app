package com.hackymax.music.network

import android.content.Context
import com.hackymax.music.data.HackyMusicDb
import com.hackymax.music.model.LyricsLine
import com.hackymax.music.model.LyricsResult
import com.hackymax.music.model.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object LyricsClient {
  private val LRC_TIME_REGEX = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?\\]")

  fun parseLrc(raw: String): List<LyricsLine> {
    val lines = mutableListOf<LyricsLine>()
    raw.lineSequence().forEach { line ->
      val matches = LRC_TIME_REGEX.findAll(line).toList()
      if (matches.isEmpty()) return@forEach
      val text = line.replace(LRC_TIME_REGEX, "").trim()
      if (text.isBlank()) return@forEach
      for (m in matches) {
        val min = m.groupValues[1].toLongOrNull() ?: 0L
        val sec = m.groupValues[2].toLongOrNull() ?: 0L
        val fracRaw = m.groupValues[3]
        val ms = when (fracRaw.length) {
          0 -> 0L
          1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
          2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
          else -> fracRaw.take(3).toLongOrNull() ?: 0L
        }
        lines.add(LyricsLine(timeMs = (min * 60L + sec) * 1000L + ms, text = text))
      }
    }
    return lines.sortedBy { it.timeMs }
  }

  private fun cleanQueryPart(raw: String): String {
    return raw
      .replace(Regex("\\s*[\\(\\[]?(?:official\\s*(?:music\\s*)?video|official\\s*audio|lyrics?|lyric\\s*video|hd|4k|remastered|visualizer|audio)[\\)\\]]?", RegexOption.IGNORE_CASE), "")
      .replace(Regex("\\s*\\(feat\\..*?\\)", RegexOption.IGNORE_CASE), "")
      .replace(Regex("\\s*ft\\..*$", RegexOption.IGNORE_CASE), "")
      .replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "")
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  suspend fun fetchLyrics(context: Context, track: MusicTrack): LyricsResult = withContext(Dispatchers.IO) {
    val db = HackyMusicDb.get(context)
    db.getCachedLyrics(track.id, ::parseLrc)?.let { cached ->
      if (cached.syncedLines.isNotEmpty() || cached.plainLyrics.isNotBlank() || cached.isInstrumental) {
        return@withContext cached
      }
    }

    val cleanTitle = cleanQueryPart(track.title)
    val cleanArtist = cleanQueryPart(track.artist)
    val durSec = (track.durationMs / 1000L).coerceAtLeast(0L)

    // 1. Exact LRCLIB lookup
    val exactUrl = buildString {
      append("https://lrclib.net/api/get?track_name=")
      append(URLEncoder.encode(cleanTitle, "UTF-8"))
      append("&artist_name=")
      append(URLEncoder.encode(cleanArtist, "UTF-8"))
      if (durSec > 10L) append("&duration=$durSec")
    }
    val exactObj = httpGetJsonObject(exactUrl)
    if (exactObj != null) {
      val res = parseLrclibObject(track.id, exactObj, db)
      if (res != null) return@withContext res
    }

    // 2. Fuzzy LRCLIB search fallback
    val q = URLEncoder.encode("$cleanTitle $cleanArtist".trim(), "UTF-8")
    val arr = httpGetJsonArray("https://lrclib.net/api/search?q=$q")
    if (arr != null && arr.length() > 0) {
      // Prefer synced lyrics closest to duration
      var bestObj: JSONObject? = null
      var bestScore = Int.MIN_VALUE
      for (i in 0 until minOf(arr.length(), 8)) {
        val o = arr.optJSONObject(i) ?: continue
        val hasSynced = o.optString("syncedLyrics", "").isNotBlank()
        val hasPlain = o.optString("plainLyrics", "").isNotBlank()
        val oDur = o.optDouble("duration", 0.0).toLong()
        var score = 0
        if (hasSynced) score += 100
        else if (hasPlain) score += 30
        if (durSec > 10L && oDur > 0L) {
          val diff = kotlin.math.abs(oDur - durSec)
          if (diff <= 5L) score += 40 else if (diff <= 15L) score += 15 else score -= 25
        }
        if (score > bestScore) {
          bestScore = score
          bestObj = o
        }
      }
      if (bestObj != null) {
        parseLrclibObject(track.id, bestObj, db)?.let { return@withContext it }
      }
    }

    LyricsResult(trackId = track.id, provider = "LRCLIB")
  }

  private fun parseLrclibObject(trackId: String, obj: JSONObject, db: HackyMusicDb): LyricsResult? {
    val syncedRaw = obj.optString("syncedLyrics", "").takeUnless { it == "null" }.orEmpty()
    val plainRaw = obj.optString("plainLyrics", "").takeUnless { it == "null" }.orEmpty()
    val instrumental = obj.optBoolean("instrumental", false)
    if (syncedRaw.isBlank() && plainRaw.isBlank() && !instrumental) return null
    db.saveLyrics(trackId, syncedRaw, plainRaw, "LRCLIB", instrumental)
    return LyricsResult(
      trackId = trackId,
      syncedLines = if (syncedRaw.isNotBlank()) parseLrc(syncedRaw) else emptyList(),
      plainLyrics = plainRaw,
      provider = "LRCLIB",
      isInstrumental = instrumental
    )
  }

  suspend fun translateLines(lines: List<LyricsLine>, targetLang: String = "en"): List<LyricsLine> = withContext(Dispatchers.IO) {
    if (lines.isEmpty()) return@withContext lines
    try {
      val joined = lines.joinToString("\n") { it.text.replace('\n', ' ') }
      val enc = URLEncoder.encode(joined, "UTF-8")
      val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t&q=$enc"
      val arr = httpGetJsonArray(url) ?: return@withContext lines
      val segs = arr.optJSONArray(0) ?: return@withContext lines
      val sb = StringBuilder()
      for (i in 0 until segs.length()) {
        sb.append(segs.optJSONArray(i)?.optString(0, "").orEmpty())
      }
      val translatedRows = sb.toString().split('\n')
      lines.mapIndexed { idx, line ->
        val tr = translatedRows.getOrNull(idx)?.trim()
        val keep = tr?.takeIf { it.isNotBlank() && !it.equals(line.text.trim(), ignoreCase = true) }
        line.copy(translation = keep)
      }
    } catch (_: Exception) {
      lines
    }
  }

  private fun httpGetJsonObject(urlStr: String): JSONObject? {
    return try {
      val text = httpGetText(urlStr) ?: return null
      JSONObject(text)
    } catch (_: Exception) {
      null
    }
  }

  private fun httpGetJsonArray(urlStr: String): JSONArray? {
    return try {
      val text = httpGetText(urlStr) ?: return null
      JSONArray(text)
    } catch (_: Exception) {
      null
    }
  }

  private fun httpGetText(urlStr: String): String? {
    var conn: HttpURLConnection? = null
    return try {
      conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 7000
        readTimeout = 8000
        setRequestProperty("User-Agent", "HackyMusic/1.0 (Android)")
      }
      if (conn.responseCode in 200..299) {
        conn.inputStream.bufferedReader().use { it.readText() }
      } else null
    } catch (_: Exception) {
      null
    } finally {
      conn?.disconnect()
    }
  }
}
