package com.flixclusive.provider.app.nightjar.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.flixclusive.provider.app.nightjar.settings.PrefsKey
import com.flixclusive.provider.extensions.getBool
import com.flixclusive.provider.extensions.setBool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

private const val RATE = 44_100
private const val GAP_MS = 1_000L
private const val RELEASE_MS = 1_000L
private const val PEAK = 0.35

/** Two knocks for a message. */
internal class MessageSound(private val scope: CoroutineScope, private val settings: DataStore<Preferences>) {
    private val samples by lazy(::wingClap)
    private var playedAtMs = -GAP_MS

    var isOn = true
        private set

    init {
        scope.launch { isOn = settings.getBool(PrefsKey.SOUND, true) }
    }

    fun toggle(context: Context) {
        isOn = !isOn
        scope.launch { settings.setBool(PrefsKey.SOUND, isOn) }
        play(context)
    }

    // Several messages at once make one sound.
    fun play(context: Context, volume: Float = 1f) =
        guard {
            val now = SystemClock.elapsedRealtime()
            if (!isOn || now - playedAtMs < GAP_MS) return@guard
            // It is as loud as the film, so a silent phone has to be asked for.
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return@guard
            playedAtMs = now

            val track = newTrack()
            track.write(samples, 0, samples.size)
            track.setVolume(volume)
            track.play()
            scope.launch {
                try {
                    delay(RELEASE_MS)
                } finally {
                    track.release()
                }
            }
        }

    private fun newTrack() =
        AudioTrack
            .Builder()
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            ).setAudioFormat(
                AudioFormat
                    .Builder()
                    .setSampleRate(RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            ).setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
            .build()
}

// Made here, because the provider ships no files. The browser plays the same sound from relay/public/message.wav.
internal fun wingClap(): ShortArray {
    val second = (RATE * 0.085).toInt()
    val sound = DoubleArray(second + (RATE * 0.07).toInt())
    knock(900.0).forEachIndexed { i, x -> sound[i] += x }
    knock(1180.0).forEachIndexed { i, x -> sound[second + i] += 0.8 * x }

    val gain = PEAK / sound.maxOf(::abs)
    return ShortArray(sound.size + (RATE * 0.03).toInt()) { i -> ((sound.getOrNull(i) ?: 0.0) * gain * Short.MAX_VALUE).toInt().toShort() }
}

private fun knock(hz: Double): DoubleArray {
    val seconds = 0.07
    var phase = 0.0
    return DoubleArray((RATE * seconds).toInt()) { i ->
        val t = i.toDouble() / RATE
        phase += 2 * PI * hz * (1 - 0.15 * t / seconds) / RATE
        val loudness = min(1.0, t / 0.001) * exp(-t / 0.014) * min(1.0, (seconds - t) / 0.01)
        loudness * (sin(phase) + 0.4 * sin(2.7 * phase) + 0.15 * sin(4.1 * phase))
    }
}
