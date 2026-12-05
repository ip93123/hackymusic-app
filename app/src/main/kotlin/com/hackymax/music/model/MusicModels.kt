package com.hackymax.music.model

enum class TrackSource {
  YOUTUBE_MUSIC,
  LOCAL,
  SPOTIFY_MATCHED
}

enum class RepeatMode {
  OFF,
  ALL,
  ONE
}

enum class DspPreset(
  val label: String,
  val speed: Float,
  val pitch: Float,
  val bassBoost: Int,
  val reverbPreset: Int,
  val eqBandsDb: List<Float>,
  val audio8d: Boolean = false
) {
  FLAT(
    label = "Flat",
    speed = 1.0f,
    pitch = 1.0f,
    bassBoost = 0,
    reverbPreset = 0,
    eqBandsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
  ),
  SLOWED_REVERB(
    label = "Slowed + Reverb",
    speed = 0.84f,
    pitch = 0.88f,
    bassBoost = 320,
    reverbPreset = 2,
    eqBandsDb = listOf(3.5f, 3.0f, 2.0f, 0.5f, -0.5f, -1.0f, -0.5f, 0.5f, 1.0f, 0.5f)
  ),
  NIGHTCORE(
    label = "Nightcore",
    speed = 1.22f,
    pitch = 1.18f,
    bassBoost = 220,
    reverbPreset = 0,
    eqBandsDb = listOf(2.0f, 1.5f, 0.5f, 0f, 1.0f, 2.0f, 2.5f, 3.0f, 2.5f, 2.0f)
  ),
  BASS_BOOST(
    label = "Bass Boost",
    speed = 1.0f,
    pitch = 1.0f,
    bassBoost = 720,
    reverbPreset = 0,
    eqBandsDb = listOf(6.0f, 5.5f, 4.0f, 1.5f, 0f, 0f, 0.5f, 1.0f, 1.5f, 1.0f)
  ),
  VOCAL_CLEAR(
    label = "Vocal Clarity",
    speed = 1.0f,
    pitch = 1.0f,
    bassBoost = 80,
    reverbPreset = 1,
    eqBandsDb = listOf(-1.5f, -1.0f, 0f, 2.0f, 3.5f, 4.0f, 3.0f, 1.5f, 0.5f, 0f)
  ),
  AUDIO_8D(
    label = "8D Surround",
    speed = 1.0f,
    pitch = 1.0f,
    bassBoost = 240,
    reverbPreset = 2,
    eqBandsDb = listOf(2.0f, 1.5f, 0.5f, 0f, 0.5f, 1.0f, 2.0f, 2.5f, 2.0f, 1.5f),
    audio8d = true
  )
}

data class MusicTrack(
  val id: String, // YT videoId (11 chars) or "local:<mediaStoreId>"
  val title: String,
  val artist: String,
  val album: String = "",
  val durationMs: Long = 0L,
  val artworkUrl: String? = null,
  val source: TrackSource = TrackSource.YOUTUBE_MUSIC,
  val localUri: String? = null,
  val localFolder: String? = null,
  val isOfflineDownloaded: Boolean = false,
  val offlineFilePath: String? = null,
  val isFavorite: Boolean = false,
  val playlistId: String? = null,
  val spotifyId: String? = null,
  val isrc: String? = null
) {
  val isLocal: Boolean get() = source == TrackSource.LOCAL && !localUri.isNullOrBlank()
  val youtubeId: String? get() = if (!isLocal && id.length == 11) id else null
  val bestArtworkUrl: String?
    get() = artworkUrl?.takeIf { it.isNotBlank() }
      ?: youtubeId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
}

data class MusicPlaylist(
  val id: String,
  val name: String,
  val description: String = "",
  val artworkUrl: String? = null,
  val sourceLabel: String = "HackyMusic",
  val trackCount: Int = 0,
  val createdAtMs: Long = System.currentTimeMillis()
)

data class HomeShelf(
  val id: String,
  val title: String,
  val subtitle: String = "",
  val tracks: List<MusicTrack>
)

data class MixPreset(
  val id: String,
  val title: String,
  val subtitle: String,
  val query: String,
  val accentHex: Long
)

data class LyricsLine(
  val timeMs: Long,
  val text: String,
  val translation: String? = null
)

data class LyricsResult(
  val trackId: String,
  val syncedLines: List<LyricsLine> = emptyList(),
  val plainLyrics: String = "",
  val provider: String = "LRCLIB",
  val isInstrumental: Boolean = false
)

data class DspSettings(
  val preset: DspPreset = DspPreset.FLAT,
  val eqEnabled: Boolean = false,
  val eqBandsDb: List<Float> = DspPreset.FLAT.eqBandsDb, // 10 bands: 31,62,125,250,500,1k,2k,4k,8k,16k Hz (-10..+10 dB)
  val bassBoostStrength: Int = 0, // 0..1000
  val reverbPreset: Int = 0, // 0=Off, 1=Small Room, 2=Hall, 3=Cathedral
  val speed: Float = 1.0f, // 0.5x..1.75x
  val pitch: Float = 1.0f, // 0.6x..1.5x
  val normalizeAudio: Boolean = false,
  val audio8dEnabled: Boolean = false,
  val crossfadeSeconds: Int = 0, // 0..12s
  val visualizerEnabled: Boolean = true
)

data class ArtistStat(
  val artist: String,
  val playCount: Int,
  val listenMs: Long
)

data class TrackStat(
  val track: MusicTrack,
  val playCount: Int,
  val listenMs: Long
)

data class WrappedStats(
  val rangeLabel: String,
  val totalPlays: Int,
  val totalListenMs: Long,
  val uniqueTracks: Int,
  val uniqueArtists: Int,
  val peakHour: Int, // 0..23
  val topArtists: List<ArtistStat>,
  val topTracks: List<TrackStat>
)

data class PlayerUiState(
  val currentTrack: MusicTrack? = null,
  val queue: List<MusicTrack> = emptyList(),
  val currentIndex: Int = -1,
  val isPlaying: Boolean = false,
  val isLoading: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val shuffleEnabled: Boolean = false,
  val repeatMode: RepeatMode = RepeatMode.OFF,
  val dsp: DspSettings = DspSettings(),
  val sleepTimerRemainingMs: Long = 0L,
  val sleepStopAtTrackEnd: Boolean = false,
  val visualizerLevels: List<Float> = List(24) { 0.08f },
  val errorMessage: String? = null
)

data class UpdateReleaseInfo(
  val versionName: String,
  val downloadUrl: String,
  val releaseNotes: String
)
