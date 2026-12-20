package com.tnb.tools_deteksi_kebohongan.logic.analysis

import com.tnb.tools_deteksi_kebohongan.logic.model.SignalSnapshot

/** Median-like personal baseline collected during a neutral 20-second calibration. */
data class PersonalBaseline(
    val blinkPerMinute: Float = 0f,
    val blinkDeviation: Float = 4f,
    val gazeDeviationRate: Float = 0f,
    val audioRms: Float = 0.04f,
    val audioDeviation: Float = 0.04f,
    val pitchHz: Float = 180f,
    val pitchDeviation: Float = 35f,
    val mouthActivity: Float = 0.15f,
    val mouthDeviation: Float = 0.12f,
    val latencyMillis: Float = 900f,
    val latencyDeviation: Float = 600f
)

class PersonalBaselineCollector {
    private val samples = mutableListOf<SignalSnapshot>()
    private var lastSampleAtMillis = 0L

    fun add(snapshot: SignalSnapshot) {
        if (snapshot.capturedAtMillis - lastSampleAtMillis < MIN_SAMPLE_INTERVAL_MILLIS) return
        if (snapshot.faceDetected || snapshot.audioRms > 0f) {
            samples.add(snapshot)
            lastSampleAtMillis = snapshot.capturedAtMillis
        }
    }

    fun reset() {
        samples.clear()
        lastSampleAtMillis = 0L
    }

    fun build(): PersonalBaseline? {
        if (samples.size < 3) return null
        val blinkValues = samples.map { it.blinkRatePerMinute.toFloat() }
        val audioValues = samples.map { it.audioRms }
        val mouthValues = samples.map { it.mouthActivity }
        val pitchValues = samples.mapNotNull { it.pitchHz }
        val latencyValues = samples.mapNotNull { it.responseLatencyMillis?.toFloat() }

        val blinkMean = blinkValues.takeLast(BLINK_AVERAGE_SAMPLE_COUNT).average().toFloat()
        val audioMean = mean(audioValues)
        val mouthMean = mean(mouthValues)
        val pitchMean = if (pitchValues.isEmpty()) 180f else mean(pitchValues)
        val latencyMean = if (latencyValues.isEmpty()) 900f else mean(latencyValues)

        return PersonalBaseline(
            blinkPerMinute = blinkMean,
            blinkDeviation = deviation(blinkValues).coerceAtLeast(4f),
            gazeDeviationRate = gazeChanges(samples).coerceIn(0f, 1f),
            audioRms = audioMean,
            audioDeviation = deviation(audioValues).coerceAtLeast(0.02f),
            pitchHz = pitchMean,
            pitchDeviation = deviation(pitchValues).coerceAtLeast(20f),
            mouthActivity = mouthMean,
            mouthDeviation = deviation(mouthValues).coerceAtLeast(0.08f),
            latencyMillis = latencyMean,
            latencyDeviation = deviation(latencyValues).coerceAtLeast(400f)
        )
    }

    private fun gazeChanges(samples: List<SignalSnapshot>): Float {
        if (samples.size < 2) return 0f
        var changes = 0
        for (index in 1 until samples.size) {
            if (samples[index].gazeDirection != samples[index - 1].gazeDirection) changes++
        }
        return changes.toFloat() / (samples.size - 1)
    }

    private fun mean(values: List<Float>): Float =
        if (values.isEmpty()) 0f else values.average().toFloat()

    private fun deviation(values: List<Float>): Float {
        if (values.size < 2) return 0f
        val mean = mean(values)
        val variance = values.fold(0f) { sum, value -> sum + (value - mean) * (value - mean) } /
            (values.size - 1)
        return kotlin.math.sqrt(variance)
    }

    companion object {
        private const val MIN_SAMPLE_INTERVAL_MILLIS = 1_000L
        private const val BLINK_AVERAGE_SAMPLE_COUNT = 5
    }
}
