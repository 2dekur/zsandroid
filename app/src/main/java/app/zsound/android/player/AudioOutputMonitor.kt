package app.zsound.android.player

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AudioOutputKind {
    BLUETOOTH_HEADSET,
    HEADPHONES,
    SPEAKER_BT,
    USB_DAC,
    CAR,
    PHONE
}

@Immutable
data class AudioOutputInfo(
    val name: String,
    val kind: AudioOutputKind,
    val isExternal: Boolean
)

class AudioOutputMonitor(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val _outputDevice = MutableStateFlow(detectCurrent())
    val outputDevice: StateFlow<AudioOutputInfo> = _outputDevice.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }
    }

    init {
        runCatching {
            audioManager?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
        refresh()
    }

    fun refresh() {
        _outputDevice.value = detectCurrent()
    }

    fun openOutputSwitcher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val started = runCatching {
                val intent = Intent(Settings.Panel.ACTION_VOLUME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.isSuccess
            if (started) return
        }
        runCatching {
            audioManager?.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_SAME,
                AudioManager.FLAG_SHOW_UI
            )
        }
    }

    fun release() {
        runCatching { audioManager?.unregisterAudioDeviceCallback(callback) }
    }

    private fun detectCurrent(): AudioOutputInfo {
        val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        var btCandidate: AudioOutputInfo? = null
        var wiredCandidate: AudioOutputInfo? = null
        var usbCandidate: AudioOutputInfo? = null

        for (d in devices) {
            val t = d.type
            val rawName = d.productName?.toString()?.trim().orEmpty()
            val low = rawName.lowercase(Locale.ROOT)
            val isBle = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_BLE_SPEAKER)

            when {
                t == AudioDeviceInfo.TYPE_USB_HEADSET || t == AudioDeviceInfo.TYPE_USB_DEVICE -> {
                    if (usbCandidate == null) {
                        val label = rawName.takeIf { it.isNotBlank() } ?: "DAC USB"
                        usbCandidate = AudioOutputInfo(label, AudioOutputKind.USB_DAC, isExternal = true)
                    }
                }
                t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    t == AudioDeviceInfo.TYPE_LINE_ANALOG -> {
                    if (wiredCandidate == null) {
                        val label = rawName.takeIf { it.isNotBlank() } ?: "Casque filaire"
                        wiredCandidate = AudioOutputInfo(label, AudioOutputKind.HEADPHONES, isExternal = true)
                    }
                }
                t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || isBle -> {
                    if (btCandidate == null) {
                        val kind = when {
                            low.contains("car") || low.contains("auto") || low.contains("bmw") ||
                                low.contains("audi") || low.contains("mercedes") || low.contains("peugeot") ||
                                low.contains("renault") -> AudioOutputKind.CAR
                            low.contains("jbl") || low.contains("sonos") || low.contains("bose soundlink") ||
                                low.contains("marshall") || low.contains("speaker") || low.contains("enceinte") ||
                                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t == AudioDeviceInfo.TYPE_BLE_SPEAKER) -> AudioOutputKind.SPEAKER_BT
                            else -> AudioOutputKind.BLUETOOTH_HEADSET
                        }
                        val label = rawName.takeIf { it.isNotBlank() } ?: "Bluetooth"
                        btCandidate = AudioOutputInfo(label, kind, isExternal = true)
                    }
                }
            }
        }

        return usbCandidate ?: wiredCandidate ?: btCandidate
            ?: AudioOutputInfo("Haut-parleur téléphone", AudioOutputKind.PHONE, isExternal = false)
    }
}
