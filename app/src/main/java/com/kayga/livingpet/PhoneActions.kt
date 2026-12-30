package com.kayga.livingpet

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import java.text.DateFormat
import java.util.Date

/** Runs a command and returns what the pet should say about it. */
object PhoneActions {
    fun run(context: Context, command: Command): String {
        val prefs = Prefs(context)
        fun tr(so: String, en: String) = prefs.tr(so, en)
        val now = SystemClock.uptimeMillis()
        return try {
            when (command) {
                is Command.Pet -> {
                    PetController.perform(command.act, now)
                    PetController.feel(Mood.HAPPY, now)
                    tr("Haye!", "Okay!")
                }
                Command.Time -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date()).let { tr("Saacaddu waa $it", "It is $it") }
                Command.Date -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()).let { tr("Maanta waa $it", "Today is $it") }
                Command.Battery -> {
                    val level = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    tr("Baytarigu waa $level%", "Battery is at $level%")
                }
                is Command.Torch -> {
                    val cameras = context.getSystemService(CameraManager::class.java)
                    val id = cameras.cameraIdList.first {
                        cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    }
                    cameras.setTorchMode(id, command.on)
                    if (command.on) tr("Tooshka waan shiday", "Flashlight on") else tr("Tooshka waan damiyay", "Flashlight off")
                }
                is Command.Timer -> {
                    start(context, Intent(AlarmClock.ACTION_SET_TIMER)
                        .putExtra(AlarmClock.EXTRA_LENGTH, command.seconds)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                    tr("Timer-ka waan u diray app-ka saacadda", "Timer sent to the clock app")
                }
                is Command.Alarm -> {
                    start(context, Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, command.hour)
                        .putExtra(AlarmClock.EXTRA_MINUTES, command.minute)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, false))
                    tr("Alarm-ka hubi app-ka saacadda", "Check the alarm in the clock app")
                }
                is Command.Dial -> {
                    start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(command.number))))
                    tr("Lambarka waan diyaariyay, adigu riix wac", "Number is ready, press call")
                }
                is Command.Search -> {
                    start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(command.query))))
                    tr("Waan raadinayaa", "Searching")
                }
                is Command.Open -> open(context, prefs, command.app)
            }
        } catch (e: Exception) {
            PetController.feel(Mood.SAD, now)
            tr("Ma samayn karin: ", "I could not do that: ") + (e.message ?: e.javaClass.simpleName)
        }
    }

    private fun open(context: Context, prefs: Prefs, wanted: String): String {
        if (wanted == "settings") {
            start(context, Intent(Settings.ACTION_SETTINGS))
            return prefs.tr("Settings-ka waan furayaa", "Opening Settings")
        }
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
        val name = if (wanted == "browser") "chrome" else wanted
        val match = apps.firstOrNull { it.first.equals(name, true) }
            ?: apps.firstOrNull { it.first.contains(name, true) }
            ?: return prefs.tr("App-ka '$wanted' ma helin", "I did not find the app '$wanted'")
        start(context, pm.getLaunchIntentForPackage(match.second)!!)
        return prefs.tr("Waan furayaa ${match.first}", "Opening ${match.first}")
    }

    private fun start(context: Context, intent: Intent) = context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
