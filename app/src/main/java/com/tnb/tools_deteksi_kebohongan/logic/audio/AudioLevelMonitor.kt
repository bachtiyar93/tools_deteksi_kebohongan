package com.tnb.tools_deteksi_kebohongan.logic.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class AudioLevelMonitor(private val context: Context) {
    private val running = AtomicBoolean(false)
    private val sourceManager = MicrophoneSourceManager(context)
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null
    private val segmentLock = Any()
    private val segmentSamples = FloatArray(MAX_SEGMENT_SAMPLES)
    private var segmentStart = 0
    private var segmentSize = 0
    private var segmentCallback: ((FloatArray) -> Unit)? = null

    @Synchronized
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
        var selectedSource = sourceManager.selectedSource()
        if (!sourceManager.activateRoute(selectedSource)) {
            selectedSource = sourceManager.phoneSource(fallback = true)
            sourceManager.select(sourceManager.phoneSource())
        }
        var audioRecord = try {
            createAudioRecord(minimumBuffer, selectedSource)
        } catch (error: RuntimeException) {
            sourceManager.deactivateRoute()
            throw error
        }
        try {
            check(audioRecord.state == AudioRecord.STATE_INITIALIZED) {
                "AudioRecord could not be initialized."
            }
            val preferredDeviceAccepted = selectedSource.device?.let(audioRecord::setPreferredDevice) ?: true
            if (!preferredDeviceAccepted && !selectedSource.isBluetooth) {
                audioRecord.release()
                sourceManager.deactivateRoute()
                selectedSource = sourceManager.phoneSource(fallback = true)
                sourceManager.select(sourceManager.phoneSource())
                audioRecord = createAudioRecord(minimumBuffer, selectedSource)
                check(audioRecord.state == AudioRecord.STATE_INITIALIZED) {
                    "Default AudioRecord could not be initialized."
                }
            }
            audioRecord.startRecording()
            val routedDevice = audioRecord.routedDevice
            if (selectedSource.device != null &&
                routedDevice != null &&
                routedDevice.id != selectedSource.device.id &&
                (!selectedSource.isBluetooth || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            ) {
                audioRecord.stop()
                audioRecord.release()
                sourceManager.deactivateRoute()
                selectedSource = sourceManager.phoneSource(fallback = true)
                sourceManager.select(sourceManager.phoneSource())
                audioRecord = createAudioRecord(minimumBuffer, selectedSource)
                check(audioRecord.state == AudioRecord.STATE_INITIALIZED) {
                    "Default AudioRecord could not be initialized."
                }
                audioRecord.startRecording()
            }
        } catch (error: RuntimeException) {
            audioRecord.release()
            sourceManager.deactivateRoute()
            throw error
        }
        recorder = audioRecord
        onSourceChanged(selectedSource)
        segmentCallback = onSegment
        synchronized(segmentLock) {
            clearSegmentLocked()
        }
        running.set(true)
        worker = thread(name = "audio-level-monitor") {
            val samples = ShortArray(maxOf(minimumBuffer / 2, 1024))
            val analyzer = VoiceDspAnalyzer(SAMPLE_RATE, samples.size)
            var segmentActive = false
            var previousSpeaking = false
            while (running.get()) {
                val count = try {
                    audioRecord.read(samples, 0, samples.size)
                } catch (error: IllegalStateException) {
                    if (running.get()) Log.e(TAG, "AudioRecord read failed.", error)
                    running.set(false)
                    break
                }
                if (count > 0) {
                    val metrics = analyzer.analyze(samples, count)
                    if (metrics.speaking) {
                        segmentActive = true
                        appendSegment(samples, count)
                    }
                    if (previousSpeaking && !metrics.speaking && segmentActive) {
                        val completed = takeSegment()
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

    private fun createAudioRecord(
        minimumBuffer: Int,
        source: MicrophoneSource
    ): AudioRecord {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("Microphone permission is not granted.")
        }
        val audioSource = if (source.isBluetooth) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        }
        return AudioRecord(
            audioSource,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minimumBuffer, SAMPLE_RATE / 2)
        )
    }

    @Synchronized
    fun stop(onSegment: ((FloatArray) -> Unit)? = null) {
        running.set(false)
        val current = recorder
        recorder = null
        if (current != null) {
            if (current.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                try {
                    current.stop()
                } catch (error: IllegalStateException) {
                    Log.w(TAG, "AudioRecord stopped before the monitor requested it.", error)
                }
            }
        }
        worker?.join(1_000)
        worker = null
        current?.release()
        sourceManager.deactivateRoute()
        val completed = takeSegment()
        val callback = onSegment ?: segmentCallback
        if (completed != null) callback?.invoke(completed)
        segmentCallback = null
    }

    private fun appendSegment(samples: ShortArray, count: Int) {
        synchronized(segmentLock) {
            for (index in 0 until count) {
                val value = samples[index].toFloat() / Short.MAX_VALUE
                if (segmentSize < MAX_SEGMENT_SAMPLES) {
                    val writeIndex = (segmentStart + segmentSize) % MAX_SEGMENT_SAMPLES
                    segmentSamples[writeIndex] = value
                    segmentSize++
                } else {
                    segmentSamples[segmentStart] = value
                    segmentStart = (segmentStart + 1) % MAX_SEGMENT_SAMPLES
                }
            }
        }
    }

    private fun takeSegment(): FloatArray? = synchronized(segmentLock) {
        if (segmentSize < MIN_SEGMENT_SAMPLES) {
            clearSegmentLocked()
            return@synchronized null
        }
        FloatArray(segmentSize) { index ->
            segmentSamples[(segmentStart + index) % MAX_SEGMENT_SAMPLES]
        }.also { clearSegmentLocked() }
    }

    private fun clearSegmentLocked() {
        segmentStart = 0
        segmentSize = 0
    }

    companion object {
        private const val TAG = "AudioLevelMonitor"
        private const val SAMPLE_RATE = 16_000
        private const val MAX_SEGMENT_SAMPLES = SAMPLE_RATE * 30
        private const val MIN_SEGMENT_SAMPLES = SAMPLE_RATE
    }
}
