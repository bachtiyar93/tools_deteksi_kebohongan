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
    fun assess(snapshot: SignalSnapshot): ThresholdAssessment =
        assess(snapshot, null)

    fun assess(snapshot: SignalSnapshot, baseline: PersonalBaseline?): ThresholdAssessment {
        val latencyScore = if (baseline == null) {
            when (val latency = snapshot.responseLatencyMillis ?: 0L) {
                in 2500L..9999999L -> 35
                in 1800L until 2500L -> 20
                else -> 0
            }
        } else {
            val latency = snapshot.responseLatencyMillis?.toFloat() ?: baseline.latencyMillis
            val latencyDelta = kotlin.math.abs(latency - baseline.latencyMillis)
            when {
                latencyDelta >= baseline.latencyDeviation * 2.5f -> 35
                latencyDelta >= baseline.latencyDeviation * 1.5f -> 20
                else -> 0
            }
        }

        val blinkScore = if (baseline == null) {
            when (snapshot.blinkRatePerMinute) {
                in 28..Int.MAX_VALUE -> 25
                in 23..27 -> 15
                else -> 0
            }
        } else {
            val blinkDelta = kotlin.math.abs(snapshot.blinkRatePerMinute - baseline.blinkPerMinute)
            when {
                blinkDelta >= baseline.blinkDeviation * 2.5f -> 25
                blinkDelta >= baseline.blinkDeviation * 1.5f -> 15
                else -> 0
            }
        }

        val gazeScore = if (baseline == null) {
            if (snapshot.gazeDirection == GazeDirection.CENTER) 0 else 15
        } else {
            if (snapshot.gazeDirection != GazeDirection.CENTER && baseline.gazeDeviationRate < 0.25f) 15 else 0
        }

        val audioScore = if (baseline == null) {
            if (snapshot.audioRms >= 0.12f || snapshot.pitchHz != null && snapshot.pitchHz!! > 260f) 15 else 0
        } else {
            val rmsDelta = kotlin.math.abs(snapshot.audioRms - baseline.audioRms)
            val pitchDelta = snapshot.pitchHz?.let { kotlin.math.abs(it - baseline.pitchHz) } ?: 0f
            when {
                rmsDelta >= baseline.audioDeviation * 2.5f || pitchDelta >= baseline.pitchDeviation * 2.5f -> 15
                rmsDelta >= baseline.audioDeviation * 1.5f || pitchDelta >= baseline.pitchDeviation * 1.5f -> 8
                else -> 0
            }
        }

        val score = (latencyScore + blinkScore + gazeScore + audioScore).coerceIn(0, 100)
        val level = when {
            score >= 70 -> SignalRiskLevel.ELEVATED
            score >= 35 -> SignalRiskLevel.MEDIUM
            else -> SignalRiskLevel.LOW
        }
        return ThresholdAssessment(score, level, latencyScore, blinkScore, gazeScore, audioScore)
    }
}
