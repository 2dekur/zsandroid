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

@Immutable
data class AudioOutputDeviceOption(
    val id: Int,
    val name: String,
    val kind: AudioOutputKind,
    val isActive: Boolean
)

class AudioOutputMonitor(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val _outputDevice = MutableStateFlow(detectCurrent())
    val outputDevice: StateFlow<AudioOutputInfo> = _outputDevice.asStateFlow()

    private val _availableOutputs = MutableStateFlow(listOutputs())
    val availableOutputs: StateFlow<List<AudioOutputDeviceOption>> = _availableOutputs.asStateFlow()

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
        val current = detectCurrent()
        _outputDevice.value = current
        _availableOutputs.value = listOutputs(activeName = current.name)
    }

    fun openOutputSwitcher() {
        // 1. Try Android SystemUI Media Output dialog (Android 11+)
        val mediaDialogStarted = runCatching {
            val intent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
                putExtra("package_name", context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
        if (mediaDialogStarted) return

        // 2. Fallback: Android Volume Settings panel (Android 10+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val started = runCatching {
                val intent = Intent(Settings.Panel.ACTION_VOLUME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.isSuccess
            if (started) return
        }

        // 3. Last resort: show music volume UI
        runCatching {
            audioManager?.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_SAME,
                AudioManager.FLAG_SHOW_UI
            )
        }
    }

    fun openBluetoothSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun selectOutputDevice(deviceId: Int): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && audioManager != null) {
            return runCatching {
                if (deviceId == -1) {
                    audioManager.clearCommunicationDevice()
                    refresh()
                    true
                } else {
                    val target = audioManager.availableCommunicationDevices.firstOrNull { it.id == deviceId }
                    if (target != null) {
                        val ok = audioManager.setCommunicationDevice(target)
                        refresh()
                        ok
                    } else {
                        false
                    }
                }
            }.getOrDefault(false)
        }
        return false
    }

    fun release() {
        runCatching { audioManager?.unregisterAudioDeviceCallback(callback) }
    }

    private fun listOutputs(activeName: String? = null): List<AudioOutputDeviceOption> {
        val current = activeName ?: detectCurrent().name
        val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val seen = HashSet<String>()
        val out = mutableListOf<AudioOutputDeviceOption>()

        for (d in devices) {
            val info = classifyDevice(d) ?: continue
            val key = "${info.kind.name}|${info.name.lowercase(Locale.ROOT)}"
            if (seen.add(key)) {
                out.add(
                    AudioOutputDeviceOption(
                        id = d.id,
                        name = info.name,
                        kind = info.kind,
                        isActive = info.name.equals(current, ignoreCase = true)
                    )
                )
            }
        }
        val phoneName = "Haut-parleur téléphone"
        out.add(
            AudioOutputDeviceOption(
                id = -1,
                name = phoneName,
                kind = AudioOutputKind.PHONE,
                isActive = current.equals(phoneName, ignoreCase = true)
            )
        )
        return out
    }

    private fun classifyDevice(d: AudioDeviceInfo): AudioOutputInfo? {
        val t = d.type
        val rawName = d.productName?.toString()?.trim().orEmpty()
        val low = rawName.lowercase(Locale.ROOT)
        val isBle = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_BLE_SPEAKER)

        return when {
            t == AudioDeviceInfo.TYPE_USB_HEADSET || t == AudioDeviceInfo.TYPE_USB_DEVICE ->
                AudioOutputInfo(rawName.takeIf { it.isNotBlank() } ?: "DAC USB", AudioOutputKind.USB_DAC, true)
            t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                t == AudioDeviceInfo.TYPE_LINE_ANALOG ->
                AudioOutputInfo(rawName.takeIf { it.isNotBlank() } ?: "Casque filaire", AudioOutputKind.HEADPHONES, true)
            t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || isBle -> {
                val kind = when {
                    low.contains("car") || low.contains("auto") || low.contains("bmw") ||
                        low.contains("audi") || low.contains("mercedes") || low.contains("peugeot") ||
                        low.contains("renault") -> AudioOutputKind.CAR
                    low.contains("jbl") || low.contains("sonos") || low.contains("bose soundlink") ||
                        low.contains("marshall") || low.contains("speaker") || low.contains("enceinte") ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t == AudioDeviceInfo.TYPE_BLE_SPEAKER) -> AudioOutputKind.SPEAKER_BT
                    else -> AudioOutputKind.BLUETOOTH_HEADSET
                }
                AudioOutputInfo(rawName.takeIf { it.isNotBlank() } ?: "Bluetooth", kind, true)
            }
            else -> null
        }
    }

    private fun detectCurrent(): AudioOutputInfo {
        val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        var btCandidate: AudioOutputInfo? = null
        var wiredCandidate: AudioOutputInfo? = null
        var usbCandidate: AudioOutputInfo? = null

        for (d in devices) {
            val info = classifyDevice(d) ?: continue
            when (info.kind) {
                AudioOutputKind.USB_DAC -> if (usbCandidate == null) usbCandidate = info
                AudioOutputKind.HEADPHONES -> if (wiredCandidate == null) wiredCandidate = info
                else -> if (btCandidate == null) btCandidate = info
            }
        }
        return usbCandidate ?: wiredCandidate ?: btCandidate
            ?: AudioOutputInfo("Haut-parleur téléphone", AudioOutputKind.PHONE, isExternal = false)
    }
}
