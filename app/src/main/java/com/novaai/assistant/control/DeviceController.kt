package com.novaai.assistant.control

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Instant hardware & OS controls requiring zero dangerous permissions (no CAMERA permission needed for torch).
 */
class DeviceController(private val context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var torchEnabled = false

    fun setTorch(on: Boolean): String {
        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "No flashlight found on this device."

            cameraManager.setTorchMode(cameraId, on)
            torchEnabled = on
            if (on) "Flashlight ON kar di hai." else "Flashlight OFF kar di hai."
        } catch (t: Throwable) {
            "Flashlight error: ${t.message}"
        }
    }

    fun toggleTorch(): String = setTorch(!torchEnabled)

    fun adjustVolume(direction: String): String {
        return when (direction) {
            "up" -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_RAISE,
                    AudioManager.FLAG_SHOW_UI
                )
                "Volume badha diya."
            }
            "down" -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI
                )
                "Volume kam kar diya."
            }
            "mute" -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_MUTE,
                    AudioManager.FLAG_SHOW_UI
                )
                "Media volume mute kar diya."
            }
            "unmute" -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_UNMUTE,
                    AudioManager.FLAG_SHOW_UI
                )
                "Media volume unmute kar diya."
            }
            else -> "Unknown volume action: $direction"
        }
    }

    fun mediaControl(action: String): String {
        val keyCode = when (action) {
            "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return "Unknown media action: $action"
        }
        return try {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            "Media command '$action' bhej diya."
        } catch (t: Throwable) {
            "Media control failed: ${t.message}"
        }
    }

    fun openSystemScreen(target: String): String {
        val action = when (target) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "app_info" -> {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.parse("package:${appContext.packageName}")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                return runCatching {
                    appContext.startActivity(intent)
                    "Nova AI App Info khol diya. Upar ⋮ → Allow restricted settings tap karo."
                }.getOrElse { "Could not open App Info: ${it.message}" }
            }
            else -> Settings.ACTION_SETTINGS
        }
        return runCatching {
            appContext.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "$target settings khol diya."
        }.getOrElse { "Settings open nahi hua: ${it.message}" }
    }

    fun setAlarm(hour: Int, minute: Int, label: String = "Nova Alarm"): String {
        if (hour !in 0..23 || minute !in 0..59) return "Invalid alarm time: $hour:$minute"
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return runCatching {
            appContext.startActivity(intent)
            String.format(Locale.US, "Alarm set kar diya: %02d:%02d", hour, minute)
        }.getOrElse { "Clock app alarm support nahi mila: ${it.message}" }
    }

    fun setTimer(seconds: Int, label: String = "Nova Timer"): String {
        if (seconds <= 0) return "Timer duration positive hona chahiye."
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return runCatching {
            appContext.startActivity(intent)
            "Timer start kar diya: $seconds seconds."
        }.getOrElse { "Clock app timer support nahi mila: ${it.message}" }
    }

    fun batterySummary(): String {
        val status = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val plugged = status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        if (level < 0 || scale <= 0) return "Battery status abhi available nahi hai."
        val pct = (level * 100) / scale
        val charging = if (plugged != 0) " (Charging)" else ""
        return "Battery abhi $pct%$charging hai."
    }

    fun currentTimeSummary(): String {
        val sdf = SimpleDateFormat("hh:mm a, EEEE, d MMMM yyyy", Locale.ENGLISH)
        return "Abhi time hai: ${sdf.format(Date())}."
    }
}
