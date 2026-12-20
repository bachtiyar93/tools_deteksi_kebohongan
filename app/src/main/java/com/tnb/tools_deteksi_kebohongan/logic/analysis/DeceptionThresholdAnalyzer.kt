package com.tnb.tools_deteksi_kebohongan.logic.analysis

import com.tnb.tools_deteksi_kebohongan.logic.model.GazeDirection
import com.tnb.tools_deteksi_kebohongan.logic.model.SignalSnapshot

enum class SignalRiskLevel {
    LOW,
    MEDIUM,
    ELEVATED
}

data class ThresholdAssessment(
    val score: Int,
    val level: SignalRiskLevel,
    val latencyScore: Int,
    val blinkScore: Int,
    val gazeScore: Int,
    val audioScore: Int
)

object DeceptionThresholdAnalyzer {
    fun assess(snapshot: SignalSnapshot): ThresholdAssessment {
        val latencyScore = when (val latency = snapshot.responseLatencyMillis ?: 0L) {
            in 2500L..9999999L -> 35
            in 1800L until 2500L -> 20
            else -> 0
        }
        val blinkScore = when (snapshot.blinkRatePerMinute) {
            in 28..Int.MAX_VALUE -> 25
            in 23..27 -> 15
            else -> 0
        }
        val gazeScore = if (snapshot.gazeDirection == GazeDirection.CENTER) 0 else 15
        val audioScore = if (snapshot.audioRms >= 0.12f || snapshot.pitchHz != null && snapshot.pitchHz!! > 260f) 15 else 0

        val score = (latencyScore + blinkScore + gazeScore + audioScore).coerceIn(0, 100)
        val level = when {
            score >= 70 -> SignalRiskLevel.ELEVATED
            score >= 35 -> SignalRiskLevel.MEDIUM
            else -> SignalRiskLevel.LOW
        }
        return ThresholdAssessment(score, level, latencyScore, blinkScore, gazeScore, audioScore)
    }
}
