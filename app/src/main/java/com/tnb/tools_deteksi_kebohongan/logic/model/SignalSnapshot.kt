package com.tnb.tools_deteksi_kebohongan.logic.model

enum class GazeDirection {
    CENTER,
    LEFT,
    RIGHT,
    UP,
    DOWN
}

data class SignalSnapshot(
    val blinkRatePerMinute: Int = 0,
    val gazeDirection: GazeDirection = GazeDirection.CENTER,
    val faceDetected: Boolean = false,
    val blendshapes: Map<String, Float> = emptyMap(),
    val audioRms: Float = 0f,
    val zeroCrossingRate: Float = 0f,
    val pitchHz: Float? = null,
    val responseLatencyMillis: Long? = null,
    val mouthActivity: Float = 0f,
    val speakingByLip: Boolean = false,
    val speechText: String = "",
    val recordingDurationMillis: Long = 0L,
    val capturedAtMillis: Long = System.currentTimeMillis()
) {
    val blendshapeCount: Int
        get() = blendshapes.size

    companion object {
        fun manualSample(): SignalSnapshot = SignalSnapshot(
            blinkRatePerMinute = 18,
            gazeDirection = GazeDirection.CENTER,
            faceDetected = true
        )
    }
}
