package com.tnb.tools_deteksi_kebohongan.logic.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class AudioLevelMonitor(private val context: Context) {
    private val running = AtomicBoolean(false)
    private val sourceManager = MicrophoneSourceManager(context)
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null
    private val segmentLock = Any()
    private val segmentSamples = ArrayList<Float>(SAMPLE_RATE * 30)
    private var segmentCallback: ((FloatArray) -> Unit)? = null

    fun start(
        onObservation: (VoiceMetrics) -> Unit,
        onSegment: (FloatArray) -> Unit,
        onSourceChanged: (MicrophoneSource) -> Unit
    ) {
        if (running.get()) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("Microphone permission is not granted.")
        }
        val minimumBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        check(minimumBuffer > 0) { "AudioRecord buffer configuration is unavailable." }
        val audioRecord = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minimumBuffer, SAMPLE_RATE / 2)
        )
        var selectedSource = sourceManager.selectedSource()
        try {
            check(audioRecord.state == AudioRecord.STATE_INITIALIZED) {
                "AudioRecord could not be initialized."
            }
            if (selectedSource.device != null && !audioRecord.setPreferredDevice(selectedSource.device)) {
                selectedSource = sourceManager.availableSources().first().copy(fallback = true)
                sourceManager.select(sourceManager.availableSources().first())
            }
            audioRecord.startRecording()
        } catch (error: RuntimeException) {
            audioRecord.release()
            throw error
        }
        recorder = audioRecord
        onSourceChanged(selectedSource)
        segmentCallback = onSegment
        synchronized(segmentLock) {
            segmentSamples.clear()
        }
        running.set(true)
        worker = thread(name = "audio-level-monitor") {
            val samples = ShortArray(maxOf(minimumBuffer / 2, 1024))
            val analyzer = VoiceDspAnalyzer(SAMPLE_RATE, samples.size)
            var segmentActive = false
            var previousSpeaking = false
            while (running.get()) {
                val count = audioRecord.read(samples, 0, samples.size)
                if (count > 0) {
                    val metrics = analyzer.analyze(samples, count)
                    if (metrics.speaking) {
                        segmentActive = true
                        synchronized(segmentLock) {
                            for (index in 0 until count) {
                                segmentSamples.add(samples[index].toFloat() / Short.MAX_VALUE)
                            }
                            if (segmentSamples.size > SAMPLE_RATE * 30) {
                                segmentSamples.subList(0, segmentSamples.size - SAMPLE_RATE * 30).clear()
                            }
                        }
                    }
                    if (previousSpeaking && !metrics.speaking && segmentActive) {
                        val completed = synchronized(segmentLock) {
                            if (segmentSamples.size >= SAMPLE_RATE) {
                                segmentSamples.toFloatArray().also { segmentSamples.clear() }
                            } else {
                                segmentSamples.clear()
                                null
                            }
                        }
                        if (completed != null) onSegment(completed)
                        segmentActive = false
                    }
                    previousSpeaking = metrics.speaking
                    onObservation(metrics)
                } else if (count < 0) {
                    running.set(false)
                }
            }
        }
    }

    fun stop(onSegment: ((FloatArray) -> Unit)? = null) {
        running.set(false)
        val current = recorder
        if (current != null) {
            if (current.recordingState == AudioRecord.RECORDSTATE_RECORDING) current.stop()
            current.release()
            recorder = null
        }
        worker?.join(500)
        worker = null
        val completed = synchronized(segmentLock) {
            if (segmentSamples.size >= SAMPLE_RATE) {
                segmentSamples.toFloatArray().also { segmentSamples.clear() }
            } else {
                segmentSamples.clear()
                null
            }
        }
        val callback = onSegment ?: segmentCallback
        if (completed != null) callback?.invoke(completed)
        segmentCallback = null
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
    }
}
