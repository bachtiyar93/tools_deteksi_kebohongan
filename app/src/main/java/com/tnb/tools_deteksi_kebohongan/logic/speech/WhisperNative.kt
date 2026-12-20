package com.tnb.tools_deteksi_kebohongan.logic.speech

import android.content.Context
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class WhisperNative(private val context: Context) : AutoCloseable {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var contextPointer = 0L

    init {
        System.loadLibrary("deteksi_whisper")
    }

    fun prepare(onReady: (Boolean) -> Unit) {
        executor.execute {
            val ready = try {
                val modelFile = copyModelFromAssets()
                contextPointer = if (modelFile != null) initModel(modelFile.absolutePath) else 0L
                contextPointer != 0L
            } catch (_: RuntimeException) {
                contextPointer = 0L
                false
            }
            onReady(ready)
        }
    }

    fun transcribe(samples: FloatArray, onText: (String) -> Unit) {
        executor.execute {
            val pointer = contextPointer
            val text = try {
                if (pointer != 0L) transcribe(pointer, samples).trim() else ""
            } catch (_: RuntimeException) {
                ""
            }
            onText(text)
        }
    }

    override fun close() {
        executor.execute { freeModel(contextPointer); contextPointer = 0L }
        executor.shutdown()
    }

    private fun copyModelFromAssets(): File? {
        return try {
            val file = File(context.filesDir, MODEL_FILE)
            if (!file.exists() || file.length() == 0L) {
                context.assets.open(MODEL_FILE).use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
            }
            file
        } catch (_: Exception) {
            null
        }
    }

    private external fun initModel(modelPath: String): Long
    private external fun freeModel(contextPointer: Long)
    private external fun transcribe(contextPointer: Long, samples: FloatArray): String

    companion object {
        private const val MODEL_FILE = "ggml-tiny-q5_1.bin"
    }
}
