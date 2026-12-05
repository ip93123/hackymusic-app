package com.hackymax.music.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.hackymax.music.model.DspSettings
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Custom Media3 PCM AudioProcessor providing:
 * 1) Real-time 8D binaural circular stereo panning (when enabled)
 * 2) Permission-free 24-bar audio-reactive visualizer amplitude levels
 */
@OptIn(UnstableApi::class)
class HackyPcmDspProcessor(
  private val onVisualizerLevels: (List<Float>) -> Unit
) : BaseAudioProcessor() {

  @Volatile var audio8dEnabled: Boolean = false
  @Volatile var visualizerEnabled: Boolean = true

  private var phaseRad = 0.0
  private var lastVizEmitNs = 0L
  private val smoothedBars = FloatArray(24) { 0.06f }

  override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
      return AudioProcessor.AudioFormat.NOT_SET
    }
    return inputAudioFormat
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining == 0) return

    val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
    val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
    val outBuf = replaceOutputBuffer(remaining)

    val is8d = audio8dEnabled && channels == 2
    val isViz = visualizerEnabled
    val nowNs = System.nanoTime()
    val shouldSampleViz = isViz && (nowNs - lastVizEmitNs >= 55_000_000L) // ~18fps smooth & battery-friendly
    val bucketSums = if (shouldSampleViz) FloatArray(24) else null
    val bucketCounts = if (shouldSampleViz) IntArray(24) else null

    val frameCount = remaining / (2 * channels)
    val phaseStep = (2.0 * PI * 0.14) / sampleRate.toDouble()

    var frameIdx = 0
    while (inputBuffer.remaining() >= 2 * channels) {
      if (channels == 2) {
        val lRaw = inputBuffer.short.toInt()
        val rRaw = inputBuffer.short.toInt()
        val lOut: Int
        val rOut: Int
        if (is8d) {
          // Smooth constant-power stereo pan LFO
          val pan = (sin(phaseRad) * 0.85) // -0.85..+0.85
          val angle = (pan + 1.0) * (PI / 4.0)
          val gL = cos(angle)
          val gR = sin(angle)
          val mono = (lRaw + rRaw) * 0.5
          lOut = ((lRaw * 0.35 + mono * 0.65) * gL * 1.18).toInt().coerceIn(-32768, 32767)
          rOut = ((rRaw * 0.35 + mono * 0.65) * gR * 1.18).toInt().coerceIn(-32768, 32767)
          phaseRad += phaseStep
          if (phaseRad > 2.0 * PI) phaseRad -= 2.0 * PI
        } else {
          lOut = lRaw
          rOut = rRaw
        }
        outBuf.putShort(lOut.toShort())
        outBuf.putShort(rOut.toShort())
        if (shouldSampleViz && bucketSums != null && bucketCounts != null && frameCount > 0) {
          val b = ((frameIdx * 24) / frameCount).coerceIn(0, 23)
          bucketSums[b] += (abs(lOut) + abs(rOut)) * 0.5f / 32768f
          bucketCounts[b]++
        }
      } else {
        var acc = 0f
        for (ch in 0 until channels) {
          val s = inputBuffer.short
          outBuf.putShort(s)
          acc += abs(s.toInt()) / 32768f
        }
        if (shouldSampleViz && bucketSums != null && bucketCounts != null && frameCount > 0) {
          val b = ((frameIdx * 24) / frameCount).coerceIn(0, 23)
          bucketSums[b] += acc / channels
          bucketCounts[b]++
        }
      }
      frameIdx++
    }
    // Copy any trailing bytes safely
    while (inputBuffer.hasRemaining()) {
      outBuf.put(inputBuffer.get())
    }
    outBuf.flip()

    if (shouldSampleViz && bucketSums != null && bucketCounts != null) {
      lastVizEmitNs = nowNs
      val outList = ArrayList<Float>(24)
      for (i in 0 until 24) {
        val raw = if (bucketCounts[i] > 0) (bucketSums[i] / bucketCounts[i]) else 0f
        val boosted = sqrt(raw.coerceIn(0f, 1f)) * 1.35f
        val target = boosted.coerceIn(0.06f, 1f)
        smoothedBars[i] = smoothedBars[i] * 0.52f + target * 0.48f
        outList.add(smoothedBars[i])
      }
      onVisualizerLevels(outList)
    }
  }
}

/**
 * Hardware AudioEffect rack attached to ExoPlayer's audioSessionId:
 * - 10-band DynamicsProcessing EQ (API 28+) with 5-band Equalizer fallback (API 26-27)
 * - BassBoost, PresetReverb, LoudnessEnhancer
 */
class AudioEffectsRack {
  companion object {
    val EQ_FREQUENCIES_HZ = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
  }

  private var sessionId: Int = 0
  private var dynamics: DynamicsProcessing? = null
  private var legacyEq: Equalizer? = null
  private var bassBoost: BassBoost? = null
  private var reverb: PresetReverb? = null
  private var loudness: LoudnessEnhancer? = null

  fun attachToSession(audioSessionId: Int, settings: DspSettings) {
    if (audioSessionId == 0 || audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
    if (audioSessionId == sessionId) {
      apply(settings)
      return
    }
    release()
    sessionId = audioSessionId
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val cfg = DynamicsProcessing.Config.Builder(
          DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
          2,
          true, 10, // 10-band PreEQ
          false, 0,
          false, 0,
          true // Limiter to avoid clipping at +10dB
        ).build()
        dynamics = DynamicsProcessing(0, audioSessionId, cfg).apply {
          enabled = settings.eqEnabled
        }
      } else {
        legacyEq = Equalizer(0, audioSessionId).apply {
          enabled = settings.eqEnabled
        }
      }
    } catch (_: Exception) {
      try {
        legacyEq = Equalizer(0, audioSessionId).apply { enabled = settings.eqEnabled }
      } catch (_: Exception) {}
    }
    try {
      bassBoost = BassBoost(0, audioSessionId)
    } catch (_: Exception) {}
    try {
      reverb = PresetReverb(0, audioSessionId)
    } catch (_: Exception) {}
    try {
      loudness = LoudnessEnhancer(audioSessionId)
    } catch (_: Exception) {}

    apply(settings)
  }

  fun apply(settings: DspSettings) {
    // 1. 10-Band EQ
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dynamics != null) {
      try {
        val dp = dynamics ?: return
        dp.enabled = settings.eqEnabled
        if (settings.eqEnabled) {
          val eq = DynamicsProcessing.Eq(true, true, 10)
          for (i in 0 until 10) {
            val gainDb = settings.eqBandsDb.getOrElse(i) { 0f }.coerceIn(-10f, 10f)
            eq.setBand(i, DynamicsProcessing.EqBand(true, EQ_FREQUENCIES_HZ[i], gainDb))
          }
          dp.setPreEqAllChannelsTo(eq)
          val limiter = DynamicsProcessing.Limiter(true, true, 0, 2f, 60f, 4f, -1.5f, 0f)
          dp.setLimiterAllChannelsTo(limiter)
        }
      } catch (_: Exception) {}
    } else if (legacyEq != null) {
      try {
        val eq = legacyEq!!
        eq.enabled = settings.eqEnabled
        if (settings.eqEnabled) {
          val bands = eq.numberOfBands.toInt().coerceAtLeast(1)
          val range = eq.bandLevelRange
          val minMb = range[0].toInt()
          val maxMb = range[1].toInt()
          for (b in 0 until bands) {
            val mappedIdx = ((b.toFloat() / bands) * 10f).toInt().coerceIn(0, 9)
            val db = settings.eqBandsDb.getOrElse(mappedIdx) { 0f }
            val mb = (db * 100f).toInt().coerceIn(minMb, maxMb)
            eq.setBandLevel(b.toShort(), mb.toShort())
          }
        }
      } catch (_: Exception) {}
    }

    // 2. Bass Boost
    try {
      bassBoost?.let { bb ->
        val str = settings.bassBoostStrength.coerceIn(0, 1000)
        bb.enabled = str > 0
        if (str > 0) bb.setStrength(str.toShort())
      }
    } catch (_: Exception) {}

    // 3. Reverb Room
    try {
      reverb?.let { rv ->
        val preset = when (settings.reverbPreset) {
          1 -> PresetReverb.PRESET_SMALLROOM
          2 -> PresetReverb.PRESET_LARGEHALL
          3 -> PresetReverb.PRESET_PLATE
          else -> PresetReverb.PRESET_NONE
        }
        rv.preset = preset
        rv.enabled = preset != PresetReverb.PRESET_NONE
      }
    } catch (_: Exception) {}

    // 4. Loudness Normalization
    try {
      loudness?.let { ln ->
        ln.enabled = settings.normalizeAudio
        if (settings.normalizeAudio) ln.setTargetGain(450)
      }
    } catch (_: Exception) {}
  }

  fun release() {
    runCatching { dynamics?.release() }
    runCatching { legacyEq?.release() }
    runCatching { bassBoost?.release() }
    runCatching { reverb?.release() }
    runCatching { loudness?.release() }
    dynamics = null
    legacyEq = null
    bassBoost = null
    reverb = null
    loudness = null
    sessionId = 0
  }
}
