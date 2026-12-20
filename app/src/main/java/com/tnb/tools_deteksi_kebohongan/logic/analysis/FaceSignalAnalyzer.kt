package com.tnb.tools_deteksi_kebohongan.logic.analysis

import com.tnb.tools_deteksi_kebohongan.logic.model.GazeDirection
import com.tnb.tools_deteksi_kebohongan.logic.model.SignalSnapshot
import com.tnb.tools_deteksi_kebohongan.logic.audio.VoiceMetrics
import java.util.ArrayDeque

class FaceSignalAnalyzer {
    private val blinkEvents = ArrayDeque<Long>()
    private var wasBlinking = false
    private val blinkThreshold = 0.55f

    fun analyze(
        blendshapes: Map<String, Float>,
        voiceMetrics: VoiceMetrics = VoiceMetrics()
    ): SignalSnapshot {
        val now = System.currentTimeMillis()
        val blinking = maxOf(
            blendshapes["eyeBlinkLeft"] ?: 0f,
            blendshapes["eyeBlinkRight"] ?: 0f
        ) >= blinkThreshold
        if (blinking && !wasBlinking) blinkEvents.addLast(now)
        wasBlinking = blinking
        while (blinkEvents.isNotEmpty() && now - blinkEvents.first() >= 60_000L) {
            blinkEvents.removeFirst()
        }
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
            blinkRatePerMinute = blinkEvents.size,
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

    fun reset() {
        blinkEvents.clear()
        wasBlinking = false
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
