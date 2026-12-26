package com.noop.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

// MARK: - Mindfulness sounds: the bell is synthesised on the device; the background loops are recorded files (res/raw)

private const val SAMPLE_RATE = 22_050

/** A struck singing bowl: three partials that die away at their own rates over four seconds. */
internal fun bellSamples(sampleRate: Int = SAMPLE_RATE): ShortArray {
    val total = sampleRate * 4
    val partials = listOf(Triple(432.0, 0.60, 1.1), Triple(1_170.0, 0.28, 0.7), Triple(2_300.0, 0.12, 0.35))
    val attack = sampleRate / 100
    return ShortArray(total) { i ->
        val t = i.toDouble() / sampleRate
        val tone = partials.sumOf { (hz, level, decay) -> level * exp(-t / decay) * sin(2.0 * PI * hz * t) }
        // A short rise so it does not click, and a fade over the last half second so it ends at silence.
        val edge = minOf(1.0, i.toDouble() / attack, (total - i).toDouble() / (sampleRate / 2))
        (tone * edge * 0.55 * Short.MAX_VALUE).toInt().toShort()
    }
}

/** RS-11: the loops that can play under a session, recorded files in res/raw. */
internal enum class MindAmbient(val raw: Int) {
    WHITE_NOISE(com.noop.R.raw.mind_white_noise),
    DEEP_MEDITATION(com.noop.R.raw.mind_deep_meditation),
}

/** Plays the session's bell (synthesised) and a looping background sound (recorded), on the media volume. [release] stops both. */
internal class MindSoundPlayer(private val context: android.content.Context) {
    private var bell: AudioTrack? = null
    private var ambient: android.media.MediaPlayer? = null
    private var ambientKind: MindAmbient? = null

    fun bell() {
        val track = bell ?: build(bellSamples()).also { bell = it } ?: return
        runCatching {
            track.stop()
            track.reloadStaticData()
            track.play()
        }
    }

    /** Play [kind] on a loop, or pause when it is null. Switching sound replaces the loop. */
    fun ambient(kind: MindAmbient?) {
        if (kind == null) {
            runCatching { ambient?.pause() }
            return
        }
        if (kind != ambientKind) {
            runCatching { ambient?.release() }
            ambient = runCatching {
                android.media.MediaPlayer.create(
                    context, kind.raw,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                    (context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager).generateAudioSessionId(),
                )?.apply { isLooping = true }
            }.getOrNull()
            ambientKind = kind
        }
        runCatching { ambient?.start() }
    }

    fun release() {
        runCatching { bell?.release() }
        runCatching { ambient?.release() }
        bell = null
        ambient = null
        ambientKind = null
    }

    private fun build(samples: ShortArray): AudioTrack? = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(samples.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
            .also { it.write(samples, 0, samples.size) }
    }.getOrNull()
}
