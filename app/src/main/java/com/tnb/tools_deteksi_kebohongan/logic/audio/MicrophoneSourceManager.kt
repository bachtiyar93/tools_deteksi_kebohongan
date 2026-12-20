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
) {
    val isBluetooth: Boolean
        get() = labelKey == "microphone_bluetooth"
}

class MicrophoneSourceManager(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private var previousAudioMode: Int? = null
    private var previousCommunicationDevice: AudioDeviceInfo? = null
    private var routeActive = false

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

    fun activateRoute(source: MicrophoneSource): Boolean {
        deactivateRoute()
        if (!source.isBluetooth) return true

        return try {
            previousAudioMode = audioManager.mode
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val outputs = audioManager.availableCommunicationDevices
                val selectedName = source.deviceName.trim()
                val device = outputs.firstOrNull {
                    it.type in bluetoothDeviceTypes() &&
                        (selectedName.isBlank() ||
                            it.productName.toString().equals(selectedName, ignoreCase = true))
                } ?: outputs.firstOrNull { it.type in bluetoothDeviceTypes() }

                if (device == null) {
                    restoreAudioMode()
                    false
                } else {
                    previousCommunicationDevice = audioManager.communicationDevice
                    routeActive = audioManager.setCommunicationDevice(device)
                    if (!routeActive) restoreRoute()
                    routeActive
                }
            } else {
                audioManager.startBluetoothSco()
                audioManager.isBluetoothScoOn = true
                routeActive = true
                true
            }
        } catch (error: SecurityException) {
            restoreRoute()
            false
        } catch (error: IllegalStateException) {
            restoreRoute()
            false
        }
    }

    fun deactivateRoute() {
        restoreRoute()
    }

    fun phoneSource(fallback: Boolean = false): MicrophoneSource =
        defaultSource().copy(fallback = fallback)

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

    private fun bluetoothDeviceTypes(): Set<Int> {
        val types = mutableSetOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            types.add(AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        return types
    }

    private fun restoreRoute() {
        if (routeActive) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
                previousCommunicationDevice?.let(audioManager::setCommunicationDevice)
            } else {
                audioManager.isBluetoothScoOn = false
                audioManager.stopBluetoothSco()
            }
        }
        routeActive = false
        previousCommunicationDevice = null
        restoreAudioMode()
    }

    private fun restoreAudioMode() {
        previousAudioMode?.let { audioManager.mode = it }
        previousAudioMode = null
    }

    companion object {
        private const val PREFERENCES = "microphone_source"
        private const val KEY_SELECTED = "selected_input"
        private const val DEFAULT_KEY = "default_phone_microphone"
    }
}
