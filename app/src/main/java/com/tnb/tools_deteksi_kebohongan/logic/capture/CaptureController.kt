package com.tnb.tools_deteksi_kebohongan.logic.capture

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.tnb.tools_deteksi_kebohongan.logic.analysis.FaceSignalAnalyzer
import com.tnb.tools_deteksi_kebohongan.logic.audio.AudioLevelMonitor
import com.tnb.tools_deteksi_kebohongan.logic.audio.MicrophoneSource
import com.tnb.tools_deteksi_kebohongan.logic.audio.VoiceMetrics
import com.tnb.tools_deteksi_kebohongan.logic.speech.WhisperNative
import com.tnb.tools_deteksi_kebohongan.logic.model.SignalSnapshot
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

enum class CameraState {
    READY,
    ERROR,
    MODEL_ERROR,
    FRAME_ERROR
}

class CaptureController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val onSignal: (SignalSnapshot) -> Unit,
    private val onCameraState: (CameraState) -> Unit,
    private val onAudioUnavailable: () -> Unit,
    private val onMicrophoneSource: (MicrophoneSource) -> Unit,
    private val onFrameError: (String) -> Unit,
    private val onRecordingState: (Boolean) -> Unit,
    private val onTranscriptStatus: (String) -> Unit,
    private val onTranscript: (String) -> Unit
) {
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val frameInFlight = AtomicBoolean(false)
    private val consecutiveFrameFailures = AtomicInteger(0)
    private val signalAnalyzer = FaceSignalAnalyzer()
    private val audioMonitor = AudioLevelMonitor(context)
    private val whisperNative = WhisperNative(context)
    @Volatile private var isRecording = false
    @Volatile private var automaticListening = false
    @Volatile private var voiceMetrics = VoiceMetrics()
    @Volatile private var whisperReady: Boolean? = null
    @Volatile private var modelFailed = false
    @Volatile private var frameProcessingFailed = false
    private var faceLandmarker: FaceLandmarker? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var previewView: PreviewView? = null
    private var isFrontCamera = false
    private var lastTimestamp = 0L

    init {
        whisperNative.prepare { ready ->
            whisperReady = ready
            if (!ready) onTranscriptStatus("unavailable")
        }
    }

    fun bind(preview: PreviewView, frontCamera: Boolean = false) {
        previewView = preview
        isFrontCamera = frontCamera
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                try {
                    cameraProvider = providerFuture.get()
                    bindUseCases()
                } catch (error: java.util.concurrent.ExecutionException) {
                    Log.e(TAG, "Camera provider could not be initialized.", error)
                    onCameraState(CameraState.ERROR)
                } catch (error: InterruptedException) {
                    Thread.currentThread().interrupt()
                    Log.e(TAG, "Camera initialization was interrupted.", error)
                    onCameraState(CameraState.ERROR)
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun switchCamera() {
        isFrontCamera = !isFrontCamera
        if (modelFailed || frameProcessingFailed) {
            faceLandmarker?.close()
            faceLandmarker = null
            modelFailed = false
            frameProcessingFailed = false
            consecutiveFrameFailures.set(0)
        }
        bindUseCases()
    }

    fun startAutomaticListening(): Boolean {
        if (automaticListening) return true
        audioMonitor.stop()
        automaticListening = true
        setRecording(false)
        try {
            audioMonitor.start(
                onObservation = { metrics ->
                    voiceMetrics = metrics
                    if (automaticListening && metrics.speaking != isRecording) {
                        setRecording(metrics.speaking)
                    }
                },
                onSegment = { samples -> transcribeSegment(samples) },
                onSourceChanged = onMicrophoneSource
            )
            return true
        } catch (error: IllegalStateException) {
            reportAudioUnavailable(error)
        } catch (error: SecurityException) {
            reportAudioUnavailable(error)
        } catch (error: IllegalArgumentException) {
            reportAudioUnavailable(error)
        }
        return false
    }

    fun startManualRecording(withAudioPermission: Boolean): Boolean {
        automaticListening = false
        audioMonitor.stop()
        var audioStarted = false
        if (withAudioPermission) {
            try {
                audioMonitor.start(
                    onObservation = { metrics -> voiceMetrics = metrics },
                    onSegment = { samples -> transcribeSegment(samples) },
                    onSourceChanged = onMicrophoneSource
                )
                audioStarted = true
            } catch (error: IllegalStateException) {
                reportAudioUnavailable(error)
            } catch (error: SecurityException) {
                reportAudioUnavailable(error)
            } catch (error: IllegalArgumentException) {
                reportAudioUnavailable(error)
            }
        } else {
            onAudioUnavailable()
        }
        setRecording(true)
        return audioStarted
    }

    fun stopManualRecording() {
        automaticListening = false
        audioMonitor.stop { samples -> transcribeSegment(samples) }
        setRecording(false)
    }

    fun stopAutomaticListening() {
        automaticListening = false
        audioMonitor.stop()
        setRecording(false)
    }

    fun resetSignals() {
        signalAnalyzer.reset()
        onSignal(SignalSnapshot())
    }

    fun close() {
        stopAutomaticListening()
        cameraProvider?.unbindAll()
        cameraExecutor.shutdown()
        faceLandmarker?.close()
        faceLandmarker = null
        whisperNative.close()
    }

    private fun setRecording(active: Boolean) {
        if (isRecording == active) return
        isRecording = active
        if (active) signalAnalyzer.reset()
        onRecordingState(active)
    }

    private fun transcribeSegment(samples: FloatArray) {
        if (whisperReady == false) {
            onTranscriptStatus("unavailable")
            onTranscript("")
            return
        }
        onTranscriptStatus("processing")
        whisperNative.transcribe(samples) { text ->
            onTranscriptStatus(if (text.isBlank()) "empty" else "complete")
            onTranscript(text)
        }
    }

    private fun reportAudioUnavailable(error: RuntimeException) {
        automaticListening = false
        audioMonitor.stop()
        Log.w(TAG, "Audio capture is unavailable.", error)
        onAudioUnavailable()
    }

    @OptIn(markerClass = [ExperimentalGetImage::class])
    private fun bindUseCases() {
        val provider = cameraProvider ?: return
        val preview = previewView ?: return
        val selector = CameraSelector.Builder()
            .requireLensFacing(
                if (isFrontCamera) CameraSelector.LENS_FACING_FRONT
                else CameraSelector.LENS_FACING_BACK
            )
            .build()
        val previewUseCase = Preview.Builder().build().also {
            it.setSurfaceProvider(preview.surfaceProvider)
        }
        val analysisUseCase = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also { it.setAnalyzer(cameraExecutor, ::analyzeFrame) }
        try {
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, selector, previewUseCase, analysisUseCase)
            onCameraState(CameraState.READY)
        } catch (error: IllegalArgumentException) {
            Log.w(TAG, "Camera selection is unavailable.", error)
            onCameraState(CameraState.ERROR)
        } catch (error: IllegalStateException) {
            Log.w(TAG, "Camera use cases could not be bound.", error)
            onCameraState(CameraState.ERROR)
        }
    }

    @OptIn(markerClass = [ExperimentalGetImage::class])
    private fun analyzeFrame(proxy: ImageProxy) {
        if (modelFailed || frameProcessingFailed || !frameInFlight.compareAndSet(false, true)) {
            proxy.close()
            return
        }
        var mediaImage: com.google.mediapipe.framework.image.MPImage? = null
        var bitmap: Bitmap? = null
        var processingStage = "camera frame access"
        try {
            processingStage = "FaceLandmarker initialization"
            val landmarker = faceLandmarker ?: createLandmarker().also { faceLandmarker = it }
            processingStage = "CameraX RGBA frame conversion"
            val rgbaBitmap = proxy.toBitmap()
            bitmap = rgbaBitmap
            mediaImage = BitmapImageBuilder(rgbaBitmap).build()
            processingStage = "frame rotation setup"
            val processingOptions = ImageProcessingOptions.builder()
                .setRotationDegrees(proxy.imageInfo.rotationDegrees)
                .build()
            val timestamp = maxOf(
                proxy.imageInfo.timestamp / 1_000_000L,
                lastTimestamp + 1L
            )
            lastTimestamp = timestamp
            processingStage = "FaceLandmarker inference"
            val result = landmarker.detectForVideo(mediaImage, processingOptions, timestamp)
            processingStage = "blendshape extraction"
            val shapes = result.faceBlendshapes()
                .orElse(emptyList())
                .firstOrNull()
                ?.associate { category -> category.categoryName() to category.score() }
                .orEmpty()
            onSignal(signalAnalyzer.analyze(shapes, voiceMetrics))
            consecutiveFrameFailures.set(0)
        } catch (error: RuntimeException) {
            if (modelFailed) {
                Log.e(TAG, "FaceLandmarker model initialization failed.", error)
                onCameraState(CameraState.MODEL_ERROR)
            } else {
                val failures = consecutiveFrameFailures.incrementAndGet()
                Log.e(
                    TAG,
                    "Face frame processing failed at $processingStage " +
                        "($failures/$MAX_CONSECUTIVE_FRAME_FAILURES; " +
                        "size=${proxy.width}x${proxy.height}, format=${proxy.format}, " +
                        "rotation=${proxy.imageInfo.rotationDegrees}).",
                    error
                )
                if (failures >= MAX_CONSECUTIVE_FRAME_FAILURES) {
                    frameProcessingFailed = true
                    onCameraState(CameraState.FRAME_ERROR)
                    val detail = error.message?.take(120) ?: error.javaClass.simpleName
                    onFrameError("$processingStage: $detail")
                }
            }
        } finally {
            mediaImage?.close()
            bitmap?.recycle()
            proxy.close()
            frameInFlight.set(false)
        }
    }

    private fun createLandmarker(): FaceLandmarker {
        return try {
            context.assets.open(MODEL_FILE).use { asset ->
                check(asset.read() >= 0) { "FaceLandmarker model asset is empty." }
            }
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_FILE)
                .build()
            val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumFaces(1)
                .setOutputFaceBlendshapes(true)
                .build()
            FaceLandmarker.createFromOptions(context, options)
        } catch (error: RuntimeException) {
            modelFailed = true
            Log.e(TAG, "Could not initialize FaceLandmarker from $MODEL_FILE.", error)
            throw error
        } catch (error: IOException) {
            modelFailed = true
            Log.e(TAG, "Could not read FaceLandmarker asset $MODEL_FILE.", error)
            throw IllegalStateException("Could not read FaceLandmarker asset $MODEL_FILE.", error)
        }
    }

    companion object {
        private const val TAG = "CaptureController"
        private const val MODEL_FILE = "face_landmarker.task"
        private const val MAX_CONSECUTIVE_FRAME_FAILURES = 3
    }
}
