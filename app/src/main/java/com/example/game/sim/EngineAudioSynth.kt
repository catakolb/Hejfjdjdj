package com.example.game.sim

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.data.EngineSoundProfile
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight real-time procedural PCM audio engine for car RPM rumble,
 * tire drift screech, nitro turbo spool, and dual-tone horn.
 */
class EngineAudioSynth {
    @Volatile private var running = false
    @Volatile private var enabled = true
    @Volatile private var targetRpm = 900f
    @Volatile private var throttle = 0f
    @Volatile private var slipRatio = 0f
    @Volatile private var nitroActive = false
    @Volatile private var hornActive = false
    @Volatile private var coldGasActive = false
    @Volatile private var profile = EngineSoundProfile.TURBO_I6

    private var audioThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    fun setEnabled(value: Boolean) {
        enabled = value
    }

    fun updateTelemetry(
        rpm: Float,
        throttleInput: Float,
        slip: Float,
        nitro: Boolean,
        horn: Boolean,
        soundProfile: EngineSoundProfile,
        coldGas: Boolean = false
    ) {
        targetRpm = rpm.coerceIn(800f, 8800f)
        throttle = throttleInput.coerceIn(0f, 1f)
        slipRatio = slip.coerceIn(0f, 1f)
        nitroActive = nitro
        hornActive = horn
        coldGasActive = coldGas
        profile = soundProfile
    }

    fun start() {
        if (running) return
        running = true
        audioThread = thread(name = "MetroDriveAudio", isDaemon = true) {
            runCatching {
                val sampleRate = 22050
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(2048)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                audioTrack = track
                track.play()

                val buffer = ShortArray(512)
                var phase1 = 0.0
                var phase2 = 0.0
                var phaseSub = 0.0
                var phaseHorn1 = 0.0
                var phaseHorn2 = 0.0
                var screechPhase = 0.0
                var thrusterPhase = 0.0
                var smoothRpm = 900.0
                val twoPi = 2.0 * PI
                val rng = Random(7)

                while (running) {
                    if (!enabled) {
                        buffer.fill(0)
                        track.write(buffer, 0, buffer.size)
                        continue
                    }

                    val p = profile
                    val load = throttle.toDouble()
                    val slip = slipRatio.toDouble()
                    val nitro = nitroActive
                    val horn = hornActive
                    val coldGas = coldGasActive

                    for (i in buffer.indices) {
                        smoothRpm += (targetRpm - smoothRpm) * 0.0025

                        val baseFreq = when (p) {
                            EngineSoundProfile.V8_MUSCLE -> 28.0 + (smoothRpm / 8500.0) * 145.0
                            EngineSoundProfile.HEAVY_V8 -> 24.0 + (smoothRpm / 8500.0) * 115.0
                            EngineSoundProfile.V10_EXOTIC -> 42.0 + (smoothRpm / 8500.0) * 260.0
                            EngineSoundProfile.TURBO_I6 -> 34.0 + (smoothRpm / 8500.0) * 195.0
                            EngineSoundProfile.ELECTRIC_WHINE -> 140.0 + (smoothRpm / 8500.0) * 760.0
                        }

                        phase1 = (phase1 + twoPi * baseFreq / sampleRate) % twoPi
                        phase2 = (phase2 + twoPi * (baseFreq * 2.0) / sampleRate) % twoPi
                        phaseSub = (phaseSub + twoPi * (baseFreq * 0.5) / sampleRate) % twoPi

                        val engineSample = if (p == EngineSoundProfile.ELECTRIC_WHINE) {
                            (sin(phase1) * 0.45 + sin(phase2) * 0.20) * (0.14 + load * 0.20)
                        } else {
                            val raw = sin(phaseSub) * 0.40 +
                                sin(phase1) * 0.45 +
                                sin(phase2) * (0.20 + load * 0.25)
                            // Gentle soft-clipping for warm exhaust growl
                            val driven = raw * (1.2 + load * 0.9)
                            val clipped = driven / (1.0 + kotlin.math.abs(driven))
                            clipped * (0.20 + load * 0.22 + (smoothRpm / 8500.0) * 0.14)
                        }

                        var sample = engineSample

                        // Turbo/nitro hiss
                        if (nitro) {
                            sample += (rng.nextDouble() * 2.0 - 1.0) * 0.09
                        }

                        // SpaceX COPV high-pressure cold-gas supersonic jet hiss + thruster roar
                        if (coldGas) {
                            thrusterPhase = (thrusterPhase + twoPi * 96.0 / sampleRate) % twoPi
                            val jetNoise = rng.nextDouble() * 2.0 - 1.0
                            sample += jetNoise * 0.24 + sin(thrusterPhase) * 0.14
                        }

                        // Tire screech during drift
                        if (slip > 0.22) {
                            val screechFreq = 920.0 + slip * 340.0
                            screechPhase = (screechPhase + twoPi * screechFreq / sampleRate) % twoPi
                            val noise = rng.nextDouble() * 2.0 - 1.0
                            sample += (sin(screechPhase) * 0.6 + noise * 0.4) * (slip - 0.2) * 0.26
                        }

                        // Dual-tone European car horn
                        if (horn) {
                            phaseHorn1 = (phaseHorn1 + twoPi * 410.0 / sampleRate) % twoPi
                            phaseHorn2 = (phaseHorn2 + twoPi * 515.0 / sampleRate) % twoPi
                            sample += (sin(phaseHorn1) + sin(phaseHorn2)) * 0.22
                        }

                        val pcm = (sample.coerceIn(-0.95, 0.95) * 24000.0).toInt().toShort()
                        buffer[i] = pcm
                    }
                    track.write(buffer, 0, buffer.size)
                }

                track.stop()
                track.release()
                audioTrack = null
            }
        }
    }

    fun stop() {
        running = false
        runCatching { audioThread?.join(150) }
        audioThread = null
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
    }
}
