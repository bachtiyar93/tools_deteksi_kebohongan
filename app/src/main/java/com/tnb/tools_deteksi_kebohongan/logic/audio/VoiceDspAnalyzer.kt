package com.tnb.tools_deteksi_kebohongan.logic.audio

import android.os.SystemClock

data class VoiceMetrics(
    val intensityRms: Float = 0f,
    val zeroCrossingRate: Float = 0f,
    val pitchHz: Float? = null,
    val speaking: Boolean = false,
    val responseLatencyMillis: Long? = null
)

class VoiceDspAnalyzer(
    private val sampleRate: Int,
    frameSize: Int
) {
    private val normalizedSamples = FloatArray(frameSize)
    private val maxLag = sampleRate / MIN_PITCH_HZ
    private val minLag = sampleRate / MAX_PITCH_HZ
    private val difference = DoubleArray(maxLag + 1)
    private val cumulativeDifference = DoubleArray(maxLag + 1)
    private var speechCandidateAt = 0L
    private var lastSpeechAt = 0L
    private var silenceStartedAt: Long? = null
    private var speaking = false
    private var responseLatencyMillis: Long? = null

    fun analyze(samples: ShortArray, count: Int): VoiceMetrics {
        require(count in 1..minOf(samples.size, normalizedSamples.size))
        var energy = 0.0
        var crossings = 0
        var previous = 0f
        for (index in 0 until count) {
            val sample = samples[index].toFloat() / Short.MAX_VALUE
            normalizedSamples[index] = sample
            energy += sample * sample
            if (index > 0 && ((sample >= 0f) != (previous >= 0f))) crossings++
            previous = sample
        }
        val rms = kotlin.math.sqrt(energy / count).toFloat()
        val zeroCrossingRate = if (count > 1) crossings.toFloat() / (count - 1) else 0f
        val pitch = if (rms >= SPEECH_THRESHOLD) estimatePitch(count) else null
        val now = SystemClock.elapsedRealtime()
        val voicedFrame = rms >= SPEECH_THRESHOLD && zeroCrossingRate <= MAX_VOICED_ZCR
        if (voicedFrame) {
            if (speechCandidateAt == 0L) speechCandidateAt = now
            lastSpeechAt = now
            if (!speaking && now - speechCandidateAt >= SPEECH_ONSET_MILLIS) {
                speaking = true
                responseLatencyMillis = silenceStartedAt?.let {
                    val gap = (speechCandidateAt - it).coerceAtLeast(0L)
                    gap.takeIf { it <= MAX_RESPONSE_GAP_MILLIS }
                }
                silenceStartedAt = null
            }
        } else {
            speechCandidateAt = 0L
            if (speaking && now - lastSpeechAt >= SPEECH_SILENCE_MILLIS) {
                speaking = false
                silenceStartedAt = lastSpeechAt
            }
        }
        return VoiceMetrics(
            intensityRms = rms,
            zeroCrossingRate = zeroCrossingRate,
            pitchHz = pitch,
            speaking = speaking,
            responseLatencyMillis = responseLatencyMillis
        )
    }

    private fun estimatePitch(count: Int): Float? {
        if (count <= maxLag + minLag) return null
        difference.fill(0.0)
        cumulativeDifference.fill(1.0)
        for (lag in 1..maxLag) {
            var sum = 0.0
            val limit = count - lag
            for (index in 0 until limit) {
                val delta = normalizedSamples[index] - normalizedSamples[index + lag]
                sum += delta * delta
            }
            difference[lag] = sum
            cumulativeDifference[lag] = sum
        }
        var cumulativeSum = 0.0
        for (lag in 1..maxLag) {
            cumulativeSum += difference[lag]
            cumulativeDifference[lag] = if (cumulativeSum > 0.0) {
                difference[lag] * lag / cumulativeSum
            } else {
                1.0
            }
        }
        var lag = minLag
        while (lag <= maxLag && cumulativeDifference[lag] >= YIN_THRESHOLD) lag++
        if (lag > maxLag) return null
        while (lag < maxLag && cumulativeDifference[lag + 1] < cumulativeDifference[lag]) lag++
        val refinedLag = parabolicLag(lag)
        val pitch = (sampleRate / refinedLag).toFloat()
        return pitch.takeIf { it in MIN_PITCH_HZ.toFloat()..MAX_PITCH_HZ.toFloat() }
    }

    private fun parabolicLag(lag: Int): Double {
        if (lag <= 1 || lag >= maxLag) return lag.toDouble()
        val previous = cumulativeDifference[lag - 1]
        val current = cumulativeDifference[lag]
        val next = cumulativeDifference[lag + 1]
        val denominator = 2.0 * (previous - 2.0 * current + next)
        if (denominator == 0.0) return lag.toDouble()
        val adjustment = (previous - next) / denominator
        return lag + adjustment.coerceIn(-1.0, 1.0)
    }

    companion object {
        private const val MIN_PITCH_HZ = 70
        private const val MAX_PITCH_HZ = 450
        private const val SPEECH_THRESHOLD = 0.012f
        private const val MAX_VOICED_ZCR = 0.72f
        private const val YIN_THRESHOLD = 0.15
        private const val SPEECH_ONSET_MILLIS = 120L
        private const val SPEECH_SILENCE_MILLIS = 900L
        private const val MAX_RESPONSE_GAP_MILLIS = 15_000L
    }
}
