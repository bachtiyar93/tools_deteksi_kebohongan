package com.tnb.tools_deteksi_kebohongan.logic

import com.tnb.tools_deteksi_kebohongan.logic.analysis.FaceSignalAnalyzer
import com.tnb.tools_deteksi_kebohongan.logic.model.GazeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceSignalAnalyzerTest {
    @Test
    fun detectsBlendshapesAndEyeDirection() {
        val result = FaceSignalAnalyzer().analyze(
            mapOf(
                "eyeLookOutLeft" to 0.8f,
                "eyeLookInRight" to 0.7f,
                "jawOpen" to 0.1f
            ),
            audioRms = 0.2f
        )

        assertTrue(result.faceDetected)
        assertEquals(3, result.blendshapeCount)
        assertEquals(GazeDirection.RIGHT, result.gazeDirection)
        assertEquals(0.2f, result.audioRms)
    }

    @Test
    fun reportsNoFaceWithoutBlendshapes() {
        val result = FaceSignalAnalyzer().analyze(emptyMap())

        assertFalse(result.faceDetected)
        assertEquals(0, result.blendshapeCount)
        assertEquals(GazeDirection.CENTER, result.gazeDirection)
    }

    @Test
    fun countsOnlyBlinkTransitions() {
        val analyzer = FaceSignalAnalyzer()

        assertEquals(1, analyzer.analyze(mapOf("eyeBlinkLeft" to 0.8f)).blinkRatePerMinute)
        assertEquals(1, analyzer.analyze(mapOf("eyeBlinkLeft" to 0.9f)).blinkRatePerMinute)
        assertEquals(1, analyzer.analyze(mapOf("eyeBlinkLeft" to 0.1f)).blinkRatePerMinute)
        assertEquals(2, analyzer.analyze(mapOf("eyeBlinkLeft" to 0.9f)).blinkRatePerMinute)
        analyzer.reset()
        assertEquals(0, analyzer.analyze(mapOf("eyeBlinkLeft" to 0.1f)).blinkRatePerMinute)
    }
}
