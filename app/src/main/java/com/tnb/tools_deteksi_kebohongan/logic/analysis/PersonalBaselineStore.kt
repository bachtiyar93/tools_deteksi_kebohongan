package com.tnb.tools_deteksi_kebohongan.logic.analysis

import android.content.Context
import androidx.core.content.edit

class PersonalBaselineStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun save(baseline: PersonalBaseline) {
        preferences.edit {
            putFloat("blink_mean", baseline.blinkPerMinute)
            putFloat("blink_deviation", baseline.blinkDeviation)
            putFloat("gaze_deviation", baseline.gazeDeviationRate)
            putFloat("audio_mean", baseline.audioRms)
            putFloat("audio_deviation", baseline.audioDeviation)
            putFloat("pitch_mean", baseline.pitchHz)
            putFloat("pitch_deviation", baseline.pitchDeviation)
            putFloat("mouth_mean", baseline.mouthActivity)
            putFloat("mouth_deviation", baseline.mouthDeviation)
            putFloat("latency_mean", baseline.latencyMillis)
            putFloat("latency_deviation", baseline.latencyDeviation)
            putBoolean("calibrated", true)
        }
    }

    fun load(): PersonalBaseline? {
        if (!preferences.getBoolean("calibrated", false)) return null
        return PersonalBaseline(
            blinkPerMinute = preferences.getFloat("blink_mean", 0f),
            blinkDeviation = preferences.getFloat("blink_deviation", 4f),
            gazeDeviationRate = preferences.getFloat("gaze_deviation", 0f),
            audioRms = preferences.getFloat("audio_mean", 0.04f),
            audioDeviation = preferences.getFloat("audio_deviation", 0.04f),
            pitchHz = preferences.getFloat("pitch_mean", 180f),
            pitchDeviation = preferences.getFloat("pitch_deviation", 35f),
            mouthActivity = preferences.getFloat("mouth_mean", 0.15f),
            mouthDeviation = preferences.getFloat("mouth_deviation", 0.12f),
            latencyMillis = preferences.getFloat("latency_mean", 900f),
            latencyDeviation = preferences.getFloat("latency_deviation", 600f)
        )
    }

    fun clear() {
        preferences.edit { clear() }
    }

    companion object {
        private const val PREF_NAME = "personal_signal_baseline"
    }
}
