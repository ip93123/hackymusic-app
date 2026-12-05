package com.hackymax.music.network

import android.content.Context
import com.hackymax.music.data.HackyMusicDb
import com.hackymax.music.model.MusicPlaylist
import com.hackymax.music.model.MusicTrack
import com.hackymax.music.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class ImportProgress(
  val statusText: String,
  val matchedCount: Int,
  val totalCount: Int
)

data class ImportedPlaylistResult(
  val playlist: MusicPlaylist,
  val tracks: List<MusicTrack>,
  val error: String? = null
)

object SpotifyImporter {
  private const val UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"

  private data class RawTrackSeed(
    val title: String,
    val artist: String,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val spotifyId: String? = null
  )

  suspend fun importFromUrl(
    context: Context,
    rawUrl: String,
    onProgress: (ImportProgress) -> Unit = {}
  ): ImportedPlaylistResult = withContext(Dispatchers.IO) {
    val cleanUrl = rawUrl.trim()
    try {
      when {
        cleanUrl.contains("spotify.com", ignoreCase = true) -> importSpotifyUrl(context, cleanUrl, onProgress)
        cleanUrl.contains("youtube.com", ignoreCase = true) || cleanUrl.contains("youtu.be", ignoreCase = true) ->
          importYoutubeUrl(context, cleanUrl, onProgress)
        cleanUrl.contains("music.apple.com", ignoreCase = true) -> importAppleMusicUrl(context, cleanUrl, onProgress)
        else -> ImportedPlaylistResult(
          MusicPlaylist(id = "err", name = ""),
          emptyList(),
          error = "Paste a public Spotify, YouTube Music, or Apple Music playlist/album/track link."
        )
      }
    } catch (e: Exception) {
      ImportedPlaylistResult(
        MusicPlaylist(id = "err", name = ""),
        emptyList(),
        error = e.message ?: "Import failed"
      )
    }
  }

  private suspend fun importSpotifyUrl(
    context: Context,
    url: String,
    onProgress: (ImportProgress) -> Unit
  ): ImportedPlaylistResult {
    val match = Regex("open\\.spotify\\.com/(?:intl-[a-z]+/)?(playlist|album|track)/([a-zA-Z0-9]+)").find(url)
      ?: return ImportedPlaylistResult(MusicPlaylist("err", ""), emptyList(), "Invalid Spotify link")
    val kind = match.groupValues[1]
    val spId = match.groupValues[2]

    onProgress(ImportProgress("Fetching Spotify $kind...", 0, 0))
    val embedUrl = "https://open.spotify.com/embed/$kind/$spId"
    val html = httpGet(embedUrl)
      ?: return ImportedPlaylistResult(MusicPlaylist("err", ""), emptyList(), "Could not reach Spotify")

    val nextDataMatch = Regex("<script id=\"__NEXT_DATA__\" type=\"application/json\">(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
      .find(html)
    val seeds = mutableListOf<RawTrackSeed>()
    var playlistTitle = "Spotify ${kind.replaceFirstChar { it.uppercase() }}"
    var coverUrl: String? = null

    if (nextDataMatch != null) {
      val root = JSONObject(nextDataMatch.groupValues[1])
      val entity = root.optJSONObject("props")
        ?.optJSONObject("pageProps")
        ?.optJSONObject("state")
        ?.optJSONObject("data")
        ?.optJSONObject("entity")
      if (entity != null) {
        playlistTitle = entity.optString("name", entity.optString("title", playlistTitle)).ifBlank { playlistTitle }
        coverUrl = extractSpotifyImage(entity)
        val trackList = entity.optJSONArray("trackList")
        if (trackList != null && trackList.length() > 0) {
          for (i in 0 until minOf(trackList.length(), 40)) {
            val t = trackList.optJSONObject(i) ?: continue
            val tTitle = t.optString("title", "").trim()
            val tArtist = t.optString("subtitle", "").trim()
            val dur = t.optLong("duration", 0L)
            val uriId = t.optString("uri", "").substringAfterLast(':').takeIf { it.isNotBlank() }
            if (tTitle.isNotBlank()) {
              seeds.add(RawTrackSeed(tTitle, tArtist, dur, coverUrl, uriId))
            }
          }
        } else if (kind == "track") {
          val tTitle = entity.optString("name", entity.optString("title", "")).trim()
          val artistsArr = entity.optJSONArray("artists")
          val artistNames = buildList {
            if (artistsArr != null) {
              for (i in 0 until artistsArr.length()) {
                artistsArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let { add(it) }
              }
            }
          }.joinToString(", ")
          val dur = entity.optLong("duration", 0L)
          if (tTitle.isNotBlank()) {
            seeds.add(RawTrackSeed(tTitle, artistNames, dur, coverUrl, spId))
          }
        }
      }
    }

    if (seeds.isEmpty()) {
      // Fallback: Spotify oEmbed for single track title
      val oembed = httpGet("https://open.spotify.com/oembed?url=$url")?.let { runCatching { JSONObject(it) }.getOrNull() }
      val title = oembed?.optString("title", "")?.trim().orEmpty()
      if (title.isNotBlank()) {
        playlistTitle = title
        coverUrl = oembed?.optString("thumbnail_url")
        seeds.add(RawTrackSeed(title, "", 0L, coverUrl, spId))
      }
    }

    if (seeds.isEmpty()) {
      return ImportedPlaylistResult(
        MusicPlaylist("err", ""),
        emptyList(),
        "No public tracks found in this Spotify link (make sure the playlist is Public)."
      )
    }

    return matchSeedsAndSave(context, playlistTitle, "Spotify", coverUrl, seeds, onProgress)
  }

  private suspend fun importAppleMusicUrl(
    context: Context,
    url: String,
    onProgress: (ImportProgress) -> Unit
  ): ImportedPlaylistResult {
    onProgress(ImportProgress("Reading Apple Music link...", 0, 0))
    val html = httpGet(url)
      ?: return ImportedPlaylistResult(MusicPlaylist("err", ""), emptyList(), "Could not reach Apple Music")
    val ldMatches = Regex("<script type=\"application/ld\\+json\">(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
      .findAll(html).toList()
    val seeds = mutableListOf<RawTrackSeed>()
    var name = "Apple Music Playlist"
    for (m in ldMatches) {
      val obj = runCatching { JSONObject(m.groupValues[1]) }.getOrNull() ?: continue
      obj.optString("name", "").takeIf { it.isNotBlank() }?.let { name = it }
      val tracks = obj.optJSONArray("track") ?: continue
      for (i in 0 until minOf(tracks.length(), 40)) {
        val tr = tracks.optJSONObject(i) ?: continue
        val t = tr.optString("name", "").trim()
        val a = tr.optJSONObject("byArtist")?.optString("name", "")?.trim().orEmpty()
        if (t.isNotBlank()) seeds.add(RawTrackSeed(t, a))
      }
    }
    if (seeds.isEmpty()) {
      val ogTitle = Regex("<meta property=\"og:title\" content=\"([^\"]+)\"").find(html)?.groupValues?.get(1).orEmpty()
      if (ogTitle.isNotBlank()) {
        name = ogTitle.substringBefore(" on Apple Music").trim()
        seeds.add(RawTrackSeed(name, ""))
      }
    }
    if (seeds.isEmpty()) {
      return ImportedPlaylistResult(MusicPlaylist("err", ""), emptyList(), "No tracks found in Apple Music link.")
    }
    return matchSeedsAndSave(context, name, "Apple Music", null, seeds, onProgress)
  }

  private suspend fun importYoutubeUrl(
    context: Context,
    url: String,
    onProgress: (ImportProgress) -> Unit
  ): ImportedPlaylistResult {
    val listId = Regex("[?&]list=([a-zA-Z0-9_-]+)").find(url)?.groupValues?.get(1)
    if (listId != null) {
      onProgress(ImportProgress("Loading YouTube playlist...", 0, 0))
      val (title, tracks) = YtMusicClient.fetchPublicYoutubePlaylist(listId)
      if (tracks.isEmpty()) {
        return ImportedPlaylistResult(MusicPlaylist("err", ""), emptyList(), "Playlist is empty or private.")
      }
      val pl = MusicPlaylist(
        id = "yt_$listId",
        name = title,
        description = "Imported from YouTube (${tracks.size} tracks)",
        artworkUrl = tracks.firstOrNull()?.bestArtworkUrl,
        sourceLabel = "YouTube Music",
        trackCount = tracks.size
      )
      HackyMusicDb.get(context).createOrUpdatePlaylist(pl, tracks)
      return ImportedPlaylistResult(pl, tracks)
    }

    val vid = Regex("(?:v=|youtu\\.be/)([a-zA-Z0-9_-]{11})").find(url)?.groupValues?.get(1)
      ?: return ImportedPlaylistResult(MusicPlaylist("err", ""), emptyList(), "No YouTube track or playlist ID found.")
    onProgress(ImportProgress("Loading YouTube track...", 0, 1))
    val queue = YtMusicClient.fetchUpNextQueue(vid)
    val track = queue.firstOrNull { it.id == vid } ?: MusicTrack(id = vid, title = "YouTube Track", artist = "YouTube Music")
    val pl = MusicPlaylist(
      id = "yt_single_$vid",
      name = track.title,
      description = "Imported from YouTube",
      artworkUrl = track.bestArtworkUrl,
      sourceLabel = "YouTube Music",
      trackCount = 1
    )
    HackyMusicDb.get(context).createOrUpdatePlaylist(pl, listOf(track))
    return ImportedPlaylistResult(pl, listOf(track))
  }

  private suspend fun matchSeedsAndSave(
    context: Context,
    playlistName: String,
    sourceLabel: String,
    coverUrl: String?,
    seeds: List<RawTrackSeed>,
    onProgress: (ImportProgress) -> Unit
  ): ImportedPlaylistResult {
    val matched = mutableListOf<MusicTrack>()
    val seenIds = HashSet<String>()
    seeds.forEachIndexed { idx, seed ->
      onProgress(ImportProgress("Matching ${idx + 1}/${seeds.size}: ${seed.title}", matched.size, seeds.size))
      val q = "${seed.title} ${seed.artist}".trim()
      val candidates = YtMusicClient.searchSongs(q, limit = 5)
      val best = if (seed.durationMs > 0L && candidates.size > 1) {
        candidates.minByOrNull { c ->
          if (c.durationMs > 0L) kotlin.math.abs(c.durationMs - seed.durationMs) else Long.MAX_VALUE / 2
        }
      } else candidates.firstOrNull()

      if (best != null && seenIds.add(best.id)) {
        matched.add(
          best.copy(
            title = seed.title.ifBlank { best.title },
            artist = seed.artist.ifBlank { best.artist },
            artworkUrl = best.bestArtworkUrl ?: seed.artworkUrl,
            source = if (sourceLabel == "Spotify") TrackSource.SPOTIFY_MATCHED else TrackSource.YOUTUBE_MUSIC,
            spotifyId = seed.spotifyId
          )
        )
      }
    }
    if (matched.isEmpty()) {
      return ImportedPlaylistResult(MusicPlaylist("err", ""), emptyList(), "Could not match tracks on YouTube Music.")
    }
    val pl = MusicPlaylist(
      id = "imp_${UUID.randomUUID().toString().take(10)}",
      name = playlistName,
      description = "Imported from $sourceLabel • ${matched.size} songs",
      artworkUrl = coverUrl ?: matched.firstOrNull()?.bestArtworkUrl,
      sourceLabel = sourceLabel,
      trackCount = matched.size
    )
    HackyMusicDb.get(context).createOrUpdatePlaylist(pl, matched)
    return ImportedPlaylistResult(pl, matched)
  }

  private fun extractSpotifyImage(entity: JSONObject): String? {
    val cover = entity.optJSONObject("coverArt")?.optJSONArray("sources")
      ?: entity.optJSONObject("visualIdentity")?.optJSONArray("image")
    if (cover != null && cover.length() > 0) {
      return cover.optJSONObject(0)?.optString("url")?.takeIf { it.startsWith("http") }
    }
    return null
  }

  private fun httpGet(urlStr: String): String? {
    var conn: HttpURLConnection? = null
    return try {
      conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 9000
        readTimeout = 10_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", UA)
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
