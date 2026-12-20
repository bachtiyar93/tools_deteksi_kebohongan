package com.tnb.tools_deteksi_kebohongan.logic.storage

import com.tnb.tools_deteksi_kebohongan.logic.analysis.DeceptionThresholdAnalyzer
import com.tnb.tools_deteksi_kebohongan.logic.analysis.PersonalBaseline
import com.tnb.tools_deteksi_kebohongan.logic.model.SignalSnapshot
import org.json.JSONArray
import org.json.JSONObject

object SignalExport {
    fun toJson(snapshot: SignalSnapshot, baseline: PersonalBaseline? = null): String {
        val assessment = DeceptionThresholdAnalyzer.assess(snapshot, baseline)
        val blendshapes = JSONArray()
        snapshot.blendshapes.toSortedMap().forEach { (name, score) ->
            blendshapes.put(JSONObject().put("name", name).put("score", score))
        }
        return JSONObject()
            .put("capturedAtMillis", snapshot.capturedAtMillis)
            .put("faceDetected", snapshot.faceDetected)
            .put("blinkRatePerMinute", snapshot.blinkRatePerMinute)
            .put("gazeDirection", snapshot.gazeDirection.name)
            .put("audioRms", snapshot.audioRms)
            .put("zeroCrossingRate", snapshot.zeroCrossingRate)
            .put("pitchHz", snapshot.pitchHz)
            .put("responseLatencyMillis", snapshot.responseLatencyMillis)
            .put("speechText", snapshot.speechText)
            .put("recordingDurationMillis", snapshot.recordingDurationMillis)
            .put("mouthActivity", snapshot.mouthActivity)
            .put("speakingByLip", snapshot.speakingByLip)
            .put("thresholdScore", assessment.score)
            .put("thresholdLevel", assessment.level.name)
            .put("baselineCalibrated", baseline != null)
            .put("blendshapeCount", snapshot.blendshapeCount)
            .put("blendshapes", blendshapes)
            .toString(2)
    }
}
