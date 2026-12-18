package app.zsound.android.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
enum class EQPreset(val title: String, val bands: List<Double>) {
    FLAT("Plat", listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)),
    BASS_BOOST("Basses+", listOf(6.0, 4.0, 1.0, 0.0, 0.5, 1.0)),
    POP("Pop", listOf(-1.0, 1.5, 3.0, 2.5, 1.0, -0.5)),
    ROCK("Rock", listOf(4.0, 2.0, -1.0, 1.5, 3.5, 4.0)),
    HIP_HOP("Hip-Hop", listOf(5.0, 3.5, 0.0, 1.0, 2.0, 3.0)),
    ELECTRONIC("Électro", listOf(4.5, 3.0, 0.5, -1.0, 2.5, 4.5)),
    VOCAL("Voix", listOf(-2.0, -0.5, 3.0, 4.0, 2.0, 0.0)),
    ACOUSTIC("Acoustique", listOf(2.0, 1.0, 1.5, 2.0, 2.5, 2.0)),
    LATE_NIGHT("Nuit", listOf(2.0, 1.5, 0.0, -1.0, -2.0, -2.5)),
    CUSTOM("Perso", listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0));

    companion object {
        val bandLabels = listOf("60", "230", "910", "3.6k", "8k", "14k")
        val bandFreqsHz = listOf(60, 230, 910, 3600, 8000, 14000)
    }
}

/**
 * Hardware-backed Android Equalizer & BassBoost bound directly to ExoPlayer's audioSessionId.
 * Automatically re-applied across track changes, queue skips, crossfades, and offline playback.
 */
class ZsoundEqualizer {
    private var attachedSessionId: Int = 0
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    private var lastEnabled: Boolean = false
    private var lastBandsDb: List<Double> = EQPreset.FLAT.bands
    private var lastBassDb: Double = 0.0

    fun attachToSession(sessionId: Int) {
        if (sessionId <= 0 || sessionId == attachedSessionId) return
        release()
        attachedSessionId = sessionId
        runCatching {
            equalizer = Equalizer(0, sessionId)
        }
        runCatching {
            bassBoost = BassBoost(0, sessionId)
        }
        apply(lastEnabled, lastBandsDb, lastBassDb)
    }

    fun apply(enabled: Boolean, bandsDb: List<Double>, bassBoostDb: Double) {
        lastEnabled = enabled
        lastBandsDb = if (bandsDb.size == 6) bandsDb else EQPreset.FLAT.bands
        lastBassDb = bassBoostDb.coerceIn(0.0, 6.0)

        runCatching {
            equalizer?.let { eq ->
                eq.enabled = enabled
                if (enabled) {
                    val range = eq.bandLevelRange
                    val minMb = range.getOrNull(0)?.toInt() ?: -1500
                    val maxMb = range.getOrNull(1)?.toInt() ?: 1500
                    val count = eq.numberOfBands.toInt()
                    for (b in 0 until count) {
                        val centerHz = (eq.getCenterFreq(b.toShort()) / 1000).coerceAtLeast(1)
                        val nearestIdx = EQPreset.bandFreqsHz.indices.minByOrNull { abs(EQPreset.bandFreqsHz[it] - centerHz) } ?: 0
                        val targetDb = lastBandsDb.getOrElse(nearestIdx) { 0.0 }.coerceIn(-12.0, 12.0)
                        val targetMb = (targetDb * 100.0).roundToInt().coerceIn(minMb, maxMb)
                        eq.setBandLevel(b.toShort(), targetMb.toShort())
                    }
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                val active = enabled && lastBassDb > 0.05
                bb.enabled = active
                if (bb.strengthSupported && active) {
                    val strength = ((lastBassDb / 6.0) * 1000.0).roundToInt().coerceIn(0, 1000)
                    bb.setStrength(strength.toShort())
                }
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
        attachedSessionId = 0
    }
}
