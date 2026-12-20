package com.tnb.tools_deteksi_kebohongan.logic.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import java.util.Locale

import androidx.core.content.edit

data class MicrophoneSource(
    val key: String,
    val device: AudioDeviceInfo?,
    val labelKey: String,
    val deviceName: String = "",
    val fallback: Boolean = false
)

class MicrophoneSourceManager(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun availableSources(): List<MicrophoneSource> {
        val sources = mutableListOf(defaultSource())
        audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter {
                it.type != AudioDeviceInfo.TYPE_BUILTIN_MIC &&
                    it.type in supportedInputTypes()
            }
            .forEach { device ->
                val typeKey = when {
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "microphone_bluetooth"
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        device.type == AudioDeviceInfo.TYPE_BLE_HEADSET -> "microphone_bluetooth"
                    device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> "microphone_wired"
                    device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && device.type == AudioDeviceInfo.TYPE_USB_HEADSET) -> "microphone_usb"
                    else -> "microphone_phone"
                }
                val name = device.productName?.toString()?.trim().orEmpty()
                val key = "${device.type}:${name.lowercase(Locale.ROOT)}"
                if (sources.none { it.key == key }) {
                    sources.add(
                        MicrophoneSource(
                            key = key,
                            device = device,
                            labelKey = typeKey,
                            deviceName = name
                        )
                    )
                }
            }
        return sources
    }

    fun selectedSource(): MicrophoneSource {
        val selectedKey = preferences.getString(KEY_SELECTED, null) ?: return defaultSource()
        val source = availableSources().firstOrNull { it.key == selectedKey }
        return source ?: defaultSource().copy(fallback = true)
    }

    fun select(source: MicrophoneSource) {
        preferences.edit {
            putString(KEY_SELECTED, if (source.device == null) null else source.key)
        }
    }

    private fun defaultSource() = MicrophoneSource(
        key = DEFAULT_KEY,
        device = null,
        labelKey = "microphone_phone"
    )

    private fun supportedInputTypes(): Set<Int> {
        val types = mutableSetOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            types.add(AudioDeviceInfo.TYPE_USB_HEADSET)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            types.add(AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        return types
    }

    companion object {
        private const val PREFERENCES = "microphone_source"
        private const val KEY_SELECTED = "selected_input"
        private const val DEFAULT_KEY = "default_phone_microphone"
    }
}
