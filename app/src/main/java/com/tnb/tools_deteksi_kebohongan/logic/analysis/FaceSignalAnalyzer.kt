package com.tnb.tools_deteksi_kebohongan.logic.analysis

import com.tnb.tools_deteksi_kebohongan.logic.model.GazeDirection
import com.tnb.tools_deteksi_kebohongan.logic.model.SignalSnapshot
import com.tnb.tools_deteksi_kebohongan.logic.audio.VoiceMetrics
import java.util.ArrayDeque
import kotlin.math.roundToInt

class FaceSignalAnalyzer {
    private val blinkEvents = ArrayDeque<Long>()
    private var wasBlinking = false
    private var observationStartedAt: Long? = null
    private val blinkThreshold = 0.55f
    private val minBlinkWindowMillis = 10_000L

    @Synchronized
    fun analyze(
        blendshapes: Map<String, Float>,
        voiceMetrics: VoiceMetrics = VoiceMetrics()
    ): SignalSnapshot {
        val now = System.currentTimeMillis()
        if (observationStartedAt == null && blendshapes.isNotEmpty()) {
            observationStartedAt = now
        }
        val blinking = maxOf(
            blendshapes["eyeBlinkLeft"] ?: 0f,
            blendshapes["eyeBlinkRight"] ?: 0f
        ) >= blinkThreshold
        if (blinking && !wasBlinking) blinkEvents.addLast(now)
        wasBlinking = blinking
        while (blinkEvents.isNotEmpty() && now - blinkEvents.first() >= 60_000L) {
            blinkEvents.removeFirst()
        }
        val observedMillis = observationStartedAt?.let { now - it } ?: 0L
        val blinkWindowMillis = observedMillis.coerceIn(minBlinkWindowMillis, 60_000L)
        val blinkRatePerMinute = (blinkEvents.size * 60_000.0 / blinkWindowMillis)
            .roundToInt()
        val mouthActivity = maxOf(
            blendshapes["jawOpen"] ?: 0f,
            blendshapes["mouthOpen"] ?: 0f,
            blendshapes["mouthFunnel"] ?: 0f,
            blendshapes["mouthPucker"] ?: 0f,
            blendshapes["mouthClose"] ?: 0f,
            blendshapes["mouthSmileLeft"] ?: 0f,
            blendshapes["mouthSmileRight"] ?: 0f,
            blendshapes["mouthPressLeft"] ?: 0f,
            blendshapes["mouthPressRight"] ?: 0f,
            blendshapes["mouthLeft"] ?: 0f,
            blendshapes["mouthRight"] ?: 0f
        ).coerceIn(0f, 1f)

        return SignalSnapshot(
            blinkRatePerMinute = blinkRatePerMinute,
            gazeDirection = estimateGaze(blendshapes),
            faceDetected = blendshapes.isNotEmpty(),
            blendshapes = blendshapes.toMap(),
            audioRms = voiceMetrics.intensityRms.coerceAtLeast(0f),
            zeroCrossingRate = voiceMetrics.zeroCrossingRate.coerceIn(0f, 1f),
            pitchHz = voiceMetrics.pitchHz,
            responseLatencyMillis = voiceMetrics.responseLatencyMillis,
            mouthActivity = mouthActivity,
            speakingByLip = mouthActivity >= 0.28f,
            capturedAtMillis = now
        )
    }

    fun analyze(blendshapes: Map<String, Float>, audioRms: Float): SignalSnapshot =
        analyze(blendshapes, VoiceMetrics(intensityRms = audioRms))

    @Synchronized
    fun reset() {
        blinkEvents.clear()
        wasBlinking = false
        observationStartedAt = null
    }

    private fun estimateGaze(scores: Map<String, Float>): GazeDirection {
        val left = (scores["eyeLookInLeft"] ?: 0f) + (scores["eyeLookOutRight"] ?: 0f)
        val right = (scores["eyeLookOutLeft"] ?: 0f) + (scores["eyeLookInRight"] ?: 0f)
        val up = (scores["eyeLookUpLeft"] ?: 0f) + (scores["eyeLookUpRight"] ?: 0f)
        val down = (scores["eyeLookDownLeft"] ?: 0f) + (scores["eyeLookDownRight"] ?: 0f)
        val strongest = maxOf(left, right, up, down)
        if (strongest < 0.55f) return GazeDirection.CENTER
        return when (strongest) {
            left -> GazeDirection.LEFT
            right -> GazeDirection.RIGHT
            up -> GazeDirection.UP
            else -> GazeDirection.DOWN
        }
    }
}
