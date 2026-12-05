package com.hackymax.music.network

import android.webkit.CookieManager
import com.hackymax.music.model.HomeShelf
import com.hackymax.music.model.MixPreset
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class ResolvedStreamCandidate(
  val url: String,
  val userAgent: String,
  val mimeType: String,
  val bitrate: Int,
  val durationMs: Long
)

object YtMusicClient {
  private const val YTM_ORIGIN = "https://music.youtube.com"
  private const val YTM_WEB_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"
  private const val ANDROID_VR_UA =
    "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
  private const val IOS_UA =
    "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
  private const val TV_UA =
    "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"

  val mixPresets: List<MixPreset> = listOf(
    MixPreset("daily", "Daily Mix", "Fresh tracks tailored for today", "top hits music official audio 2026", 0xFF3B82F6),
    MixPreset("chill", "Chill & Focus", "Ambient beats & soft vocals", "chill lofi beats study music", 0xFF14B8A6),
    MixPreset("latenight", "Late Night Drive", "Moody synth, R&B & slowed", "late night drive r&b slowed reverb songs", 0xFF8B5CF6),
    MixPreset("workout", "Gym & Phonk", "High BPM bass & energy", "phonk workout gym bass boosted music", 0xFFEF4444),
    MixPreset("2000s", "2000s Throwbacks", "Iconic pop, hip-hop & rock", "2000s greatest hits songs playlist", 0xFFF59E0B),
    MixPreset("2010s", "2010s Anthems", "Golden era chart toppers", "2010s pop hip hop hits songs", 0xFFEC4899)
  )

  fun getCurrentCookies(): String =
    runCatching {
      CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
        .ifBlank { CookieManager.getInstance().getCookie("https://www.youtube.com").orEmpty() }
    }.getOrDefault("")

  fun isSignedIn(): Boolean = extractSapisid(getCurrentCookies()) != null

  private fun extractSapisid(cookies: String): String? {
    if (cookies.isBlank()) return null
    val parts = cookies.split(';')
    for (p in parts) {
      val kv = p.trim().split('=', limit = 2)
      if (kv.size == 2 && (kv[0] == "__Secure-3PAPISID" || kv[0] == "SAPISID")) {
        return kv[1].trim().takeIf { it.isNotBlank() }
      }
    }
    return null
  }

  private fun buildSapisidHash(sapisid: String, origin: String = YTM_ORIGIN): String {
    val ts = System.currentTimeMillis() / 1000L
    val raw = "$ts $sapisid $origin"
    val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
    val hex = digest.joinToString("") { "%02x".format(it) }
    return "SAPISIDHASH ${ts}_$hex"
  }

  private fun postInnerTube(
    endpoint: String,
    payload: JSONObject,
    userAgent: String = YTM_WEB_UA,
    origin: String = YTM_ORIGIN,
    includeAuth: Boolean = true
  ): JSONObject? {
    var conn: HttpURLConnection? = null
    return try {
      val url = URL("$origin/youtubei/v1/$endpoint?prettyPrint=false")
      conn = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 9000
        readTimeout = 10000
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("User-Agent", userAgent)
        setRequestProperty("Origin", origin)
        setRequestProperty("Referer", "$origin/")
        if (includeAuth) {
          val cookies = getCurrentCookies()
          if (cookies.isNotBlank()) {
            setRequestProperty("Cookie", cookies)
            extractSapisid(cookies)?.let { sid ->
              setRequestProperty("Authorization", buildSapisidHash(sid, origin))
              setRequestProperty("X-Goog-AuthUser", "0")
            }
          }
        }
      }
      conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
      if (conn.responseCode in 200..299) {
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        JSONObject(text)
      } else null
    } catch (_: Exception) {
      null
    } finally {
      conn?.disconnect()
    }
  }

  private fun webRemixContext(): JSONObject = JSONObject().apply {
    put("client", JSONObject().apply {
      put("clientName", "WEB_REMIX")
      put("clientVersion", "1.20260401.01.00")
      put("hl", "en")
      put("gl", "US")
    })
  }

  suspend fun fetchHomeShelves(): List<HomeShelf> = withContext(Dispatchers.IO) {
    val payload = JSONObject().apply {
      put("context", webRemixContext())
      put("browseId", "FEmusic_home")
    }
    val json = postInnerTube("browse", payload) ?: return@withContext emptyList()
    val shelves = mutableListOf<HomeShelf>()
    val seenIds = HashSet<String>()

    fun walkShelves(node: Any?) {
      when (node) {
        is JSONObject -> {
          val carousel = node.optJSONObject("musicCarouselShelfRenderer")
          if (carousel != null) {
            val title = readText(
              carousel.optJSONObject("header")
                ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                ?.optJSONObject("title")
            ).ifBlank { "Quick Picks" }
            val tracks = mutableListOf<MusicTrack>()
            val contents = carousel.optJSONArray("contents")
            if (contents != null) {
              for (i in 0 until contents.length()) {
                extractTrackFromMusicItem(contents.optJSONObject(i))?.let { tr ->
                  if (seenIds.add("${title}:${tr.id}")) tracks.add(tr)
                }
              }
            }
            if (tracks.isNotEmpty()) {
              shelves.add(HomeShelf(id = "shelf_${shelves.size}", title = title, tracks = tracks.take(18)))
            }
          }
          val shelf = node.optJSONObject("musicShelfRenderer")
          if (shelf != null) {
            val title = readText(shelf.optJSONObject("title")).ifBlank { "Quick Picks" }
            val tracks = mutableListOf<MusicTrack>()
            val contents = shelf.optJSONArray("contents")
            if (contents != null) {
              for (i in 0 until contents.length()) {
                extractTrackFromMusicItem(contents.optJSONObject(i))?.let { tr ->
                  if (seenIds.add("${title}:${tr.id}")) tracks.add(tr)
                }
              }
            }
            if (tracks.isNotEmpty()) {
              shelves.add(HomeShelf(id = "mshelf_${shelves.size}", title = title, tracks = tracks.take(18)))
            }
          }
          val keys = node.keys()
          while (keys.hasNext()) {
            val k = keys.next()
            if (k != "musicCarouselShelfRenderer" && k != "musicShelfRenderer") walkShelves(node.opt(k))
          }
        }
        is JSONArray -> {
          for (i in 0 until node.length()) walkShelves(node.opt(i))
        }
      }
    }
    walkShelves(json)

    if (shelves.size < 2) {
      val trending = searchSongs("top hits trending songs official audio 2026", limit = 16)
      if (trending.isNotEmpty()) {
        shelves.add(HomeShelf("quick_picks", "Quick Picks", "Trending right now", trending))
      }
    }
    if (shelves.size < 3) {
      val chill = searchSongs("popular chill pop r&b songs official audio", limit = 14)
      if (chill.isNotEmpty()) {
        shelves.add(HomeShelf("recommended_vibes", "Recommended for You", "Fresh hits & vibes", chill))
      }
    }
    shelves.take(6)
  }

  suspend fun searchSongs(query: String, limit: Int = 24): List<MusicTrack> = withContext(Dispatchers.IO) {
    if (query.isBlank()) return@withContext emptyList()
    val payload = JSONObject().apply {
      put("context", webRemixContext())
      put("query", query.trim())
      // Songs filter param for YT Music WEB_REMIX
      put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV")
    }
    val json = postInnerTube("search", payload)
    val results = mutableListOf<MusicTrack>()
    val seen = HashSet<String>()
    if (json != null) {
      collectTracksRecursive(json, results, seen, limit)
    }
    // Fallback to unfiltered YT Music search if filtered returned empty
    if (results.isEmpty()) {
      val payload2 = JSONObject().apply {
        put("context", webRemixContext())
        put("query", query.trim())
      }
      postInnerTube("search", payload2)?.let { collectTracksRecursive(it, results, seen, limit) }
    }
    results
  }

  suspend fun fetchUpNextQueue(videoId: String, playlistId: String? = null): List<MusicTrack> = withContext(Dispatchers.IO) {
    if (videoId.length != 11) return@withContext emptyList()
    val payload = JSONObject().apply {
      put("context", webRemixContext())
      put("videoId", videoId)
      put("playlistId", playlistId?.takeIf { it.isNotBlank() } ?: "RDAMVM$videoId")
      put("isAudioOnly", true)
    }
    val json = postInnerTube("next", payload) ?: return@withContext emptyList()
    val results = mutableListOf<MusicTrack>()
    val seen = HashSet<String>()
    collectTracksRecursive(json, results, seen, 25)
    results
  }

  suspend fun fetchPublicYoutubePlaylist(playlistId: String): Pair<String, List<MusicTrack>> = withContext(Dispatchers.IO) {
    val browseId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
    val payload = JSONObject().apply {
      put("context", webRemixContext())
      put("browseId", browseId)
    }
    val json = postInnerTube("browse", payload) ?: return@withContext ("YouTube Playlist" to emptyList())
    val title = readText(
      json.optJSONObject("header")?.optJSONObject("musicDetailHeaderRenderer")?.optJSONObject("title")
        ?: json.optJSONObject("header")?.optJSONObject("musicResponsiveHeaderRenderer")?.optJSONObject("title")
    ).ifBlank { "YouTube Playlist" }
    val tracks = mutableListOf<MusicTrack>()
    val seen = HashSet<String>()
    collectTracksRecursive(json, tracks, seen, 100)
    title to tracks
  }

  suspend fun resolveAudioStreams(videoId: String): List<ResolvedStreamCandidate> = withContext(Dispatchers.IO) {
    if (videoId.length != 11) return@withContext emptyList()
    val candidates = mutableListOf<ResolvedStreamCandidate>()

    // 1. ANDROID_VR (cleanest direct audio-only Opus/M4A formats with high reliability)
    tryClientPlayer(
      videoId = videoId,
      clientName = "ANDROID_VR",
      clientVersion = "1.62.27",
      userAgent = ANDROID_VR_UA,
      origin = "https://www.youtube.com",
      extraClient = mapOf("deviceMake" to "Oculus", "deviceModel" to "Quest 3", "osName" to "Android", "osVersion" to "12L"),
      includeAuth = false
    ).let { candidates.addAll(it) }

    // 2. IOS client fallback
    if (candidates.isEmpty()) {
      tryClientPlayer(
        videoId = videoId,
        clientName = "IOS",
        clientVersion = "20.10.4",
        userAgent = IOS_UA,
        origin = "https://www.youtube.com",
        extraClient = mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iPhone", "osVersion" to "18.3.2"),
        includeAuth = false
      ).let { candidates.addAll(it) }
    }

    // 3. TVHTML5_SIMPLY_EMBEDDED_PLAYER fallback
    if (candidates.isEmpty()) {
      tryClientPlayer(
        videoId = videoId,
        clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
        clientVersion = "2.0",
        userAgent = TV_UA,
        origin = "https://www.youtube.com",
        extraClient = emptyMap(),
        includeAuth = true,
        thirdPartyEmbed = true
      ).let { candidates.addAll(it) }
    }

    // 4. WEB_REMIX authenticated fallback
    if (candidates.isEmpty()) {
      tryClientPlayer(
        videoId = videoId,
        clientName = "WEB_REMIX",
        clientVersion = "1.20260401.01.00",
        userAgent = YTM_WEB_UA,
        origin = YTM_ORIGIN,
        extraClient = emptyMap(),
        includeAuth = true
      ).let { candidates.addAll(it) }
    }

    // Prefer audio/webm Opus or audio/mp4 AAC with clean bitrate (128-256kbps)
    candidates.sortedWith(
      compareByDescending<ResolvedStreamCandidate> { it.mimeType.startsWith("audio/mp4") || it.mimeType.startsWith("audio/webm") }
        .thenByDescending { it.bitrate in 96_000..260_000 }
        .thenByDescending { it.bitrate }
    )
  }

  private fun tryClientPlayer(
    videoId: String,
    clientName: String,
    clientVersion: String,
    userAgent: String,
    origin: String,
    extraClient: Map<String, String>,
    includeAuth: Boolean,
    thirdPartyEmbed: Boolean = false
  ): List<ResolvedStreamCandidate> {
    val ctx = JSONObject().apply {
      put("client", JSONObject().apply {
        put("clientName", clientName)
        put("clientVersion", clientVersion)
        put("hl", "en")
        put("gl", "US")
        extraClient.forEach { (k, v) -> put(k, v) }
      })
      if (thirdPartyEmbed) {
        put("thirdParty", JSONObject().apply { put("embedUrl", "https://www.youtube.com/") })
      }
    }
    val payload = JSONObject().apply {
      put("context", ctx)
      put("videoId", videoId)
      put("contentCheckOk", true)
      put("racyCheckOk", true)
    }
    val resp = postInnerTube("player", payload, userAgent = userAgent, origin = origin, includeAuth = includeAuth)
      ?: return emptyList()
    val streamingData = resp.optJSONObject("streamingData") ?: return emptyList()
    val durSec = resp.optJSONObject("videoDetails")?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
    val out = mutableListOf<ResolvedStreamCandidate>()

    fun parseFormats(arr: JSONArray?) {
      if (arr == null) return
      for (i in 0 until arr.length()) {
        val f = arr.optJSONObject(i) ?: continue
        val url = f.optString("url", "").trim()
        if (url.isBlank()) continue
        val mime = f.optString("mimeType", "").substringBefore(';').trim()
        if (!mime.startsWith("audio/") && !mime.startsWith("video/mp4")) continue
        val bitrate = f.optInt("averageBitrate", f.optInt("bitrate", 0))
        val approxDur = f.optString("approxDurationMs", "").toLongOrNull() ?: (durSec * 1000L)
        out.add(
          ResolvedStreamCandidate(
            url = url,
            userAgent = userAgent,
            mimeType = mime,
            bitrate = bitrate,
            durationMs = approxDur
          )
        )
      }
    }
    parseFormats(streamingData.optJSONArray("adaptiveFormats"))
    if (out.none { it.mimeType.startsWith("audio/") }) {
      parseFormats(streamingData.optJSONArray("formats"))
    }
    return out
  }

  suspend fun reportPlaybackToYtMusic(videoId: String) = withContext(Dispatchers.IO) {
    if (!isSignedIn() || videoId.length != 11) return@withContext
    try {
      val payload = JSONObject().apply {
        put("context", webRemixContext())
        put("videoId", videoId)
      }
      val resp = postInnerTube("player", payload, includeAuth = true) ?: return@withContext
      val playbackUrl = resp.optJSONObject("playbackTracking")
        ?.optJSONObject("videostatsPlaybackUrl")
        ?.optString("baseUrl", "")
        ?.takeIf { it.startsWith("http") } ?: return@withContext
      val conn = (URL("$playbackUrl&ver=2&c=WEB_REMIX").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 4000
        readTimeout = 4000
        setRequestProperty("User-Agent", YTM_WEB_UA)
        setRequestProperty("Cookie", getCurrentCookies())
      }
      conn.responseCode
      conn.disconnect()
    } catch (_: Exception) {}
  }

  private fun collectTracksRecursive(node: Any?, out: MutableList<MusicTrack>, seen: MutableSet<String>, limit: Int) {
    if (out.size >= limit || node == null) return
    when (node) {
      is JSONObject -> {
        extractTrackFromMusicItem(node)?.let { tr ->
          if (seen.add(tr.id)) out.add(tr)
        }
        val keys = node.keys()
        while (keys.hasNext() && out.size < limit) {
          val k = keys.next()
          if (k != "musicResponsiveListItemRenderer" && k != "musicTwoRowItemRenderer" && k != "playlistPanelVideoRenderer") {
            collectTracksRecursive(node.opt(k), out, seen, limit)
          }
        }
      }
      is JSONArray -> {
        for (i in 0 until node.length()) {
          if (out.size >= limit) break
          collectTracksRecursive(node.opt(i), out, seen, limit)
        }
      }
    }
  }

  private fun extractTrackFromMusicItem(obj: JSONObject?): MusicTrack? {
    if (obj == null) return null
    val listItem = obj.optJSONObject("musicResponsiveListItemRenderer")
    if (listItem != null) {
      val vid = listItem.optJSONObject("playlistItemData")?.optString("videoId", "")
        ?.takeIf { it.length == 11 }
        ?: findVideoId(listItem) ?: return null
      val cols = listItem.optJSONArray("flexColumns") ?: return null
      val title = readFlexColumn(cols.optJSONObject(0)).ifBlank { return null }
      val subText = readFlexColumn(cols.optJSONObject(1))
      val parts = subText.split("•").map { it.trim() }.filter { it.isNotBlank() }
      val durMs = parts.lastOrNull()?.let { parseDurationMs(it) } ?: 0L
      val artist = parts.firstOrNull { !it.equals("Song", true) && !it.equals("Video", true) && parseDurationMs(it) == 0L }
        ?: "YouTube Music"
      val thumb = pickBestThumbnail(
        listItem.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")
      )
      return MusicTrack(
        id = vid,
        title = title,
        artist = artist,
        durationMs = durMs,
        artworkUrl = thumb,
        source = TrackSource.YOUTUBE_MUSIC
      )
    }

    val twoRow = obj.optJSONObject("musicTwoRowItemRenderer")
    if (twoRow != null) {
      val vid = twoRow.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId", "")
        ?.takeIf { it.length == 11 } ?: return null
      val title = readText(twoRow.optJSONObject("title")).ifBlank { return null }
      val sub = readText(twoRow.optJSONObject("subtitle"))
      val artist = sub.split("•").map { it.trim() }
        .firstOrNull { it.isNotBlank() && !it.equals("Song", true) && !it.equals("Video", true) }
        ?: "YouTube Music"
      val thumb = pickBestThumbnail(
        twoRow.optJSONObject("thumbnailRenderer")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")
      )
      return MusicTrack(
        id = vid,
        title = title,
        artist = artist,
        artworkUrl = thumb,
        source = TrackSource.YOUTUBE_MUSIC
      )
    }

    val panelItem = obj.optJSONObject("playlistPanelVideoRenderer")
    if (panelItem != null) {
      val vid = panelItem.optString("videoId", "").takeIf { it.length == 11 } ?: return null
      val title = readText(panelItem.optJSONObject("title")).ifBlank { return null }
      val artist = readText(panelItem.optJSONObject("shortBylineText"))
        .split("•").firstOrNull()?.trim().orEmpty().ifBlank { "YouTube Music" }
      val durMs = parseDurationMs(readText(panelItem.optJSONObject("lengthText")))
      val thumb = pickBestThumbnail(panelItem.optJSONObject("thumbnail"))
      return MusicTrack(
        id = vid,
        title = title,
        artist = artist,
        durationMs = durMs,
        artworkUrl = thumb,
        source = TrackSource.YOUTUBE_MUSIC
      )
    }

    return null
  }

  private fun findVideoId(obj: JSONObject): String? {
    val overlay = obj.optJSONObject("overlay")
      ?.optJSONObject("musicItemThumbnailOverlayRenderer")
      ?.optJSONObject("content")
      ?.optJSONObject("musicPlayButtonRenderer")
      ?.optJSONObject("playNavigationEndpoint")
      ?.optJSONObject("watchEndpoint")
      ?.optString("videoId", "")
    if (!overlay.isNullOrBlank() && overlay.length == 11) return overlay
    val nav = obj.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId", "")
    if (!nav.isNullOrBlank() && nav.length == 11) return nav
    return null
  }

  private fun readFlexColumn(col: JSONObject?): String =
    readText(col?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text"))

  private fun readText(obj: JSONObject?): String {
    if (obj == null) return ""
    val simple = obj.optString("simpleText", "")
    if (simple.isNotBlank()) return simple
    val runs = obj.optJSONArray("runs") ?: return ""
    val sb = StringBuilder()
    for (i in 0 until runs.length()) {
      sb.append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
    }
    return sb.toString().trim()
  }

  private fun pickBestThumbnail(thumbObj: JSONObject?): String? {
    val arr = thumbObj?.optJSONArray("thumbnails") ?: return null
    if (arr.length() == 0) return null
    val raw = arr.optJSONObject(arr.length() - 1)?.optString("url", "")?.trim().orEmpty()
    if (raw.isBlank()) return null
    // Upgrade Googleusercontent square thumbs to crisp 544x544
    return raw.replace(Regex("=w\\d+-h\\d+"), "=w544-h544")
  }

  private fun parseDurationMs(raw: String): Long {
    val clean = raw.trim()
    if (!clean.matches(Regex("^\\d{1,2}(:\\d{2}){1,2}$"))) return 0L
    val parts = clean.split(':').mapNotNull { it.toLongOrNull() }
    return when (parts.size) {
      2 -> (parts[0] * 60L + parts[1]) * 1000L
      3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
      else -> 0L
    }
  }
}
