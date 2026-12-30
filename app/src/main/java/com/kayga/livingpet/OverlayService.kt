package com.kayga.livingpet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs

/** Keeps the pet floating above the home screen and other apps. */
class OverlayService : Service() {
    private var view: PetView? = null
    private lateinit var params: WindowManager.LayoutParams
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private var dragging = false

    private val walker = object : Runnable {
        override fun run() {
            val v = view ?: return
            v.visibility = if (appOpen) View.GONE else View.VISIBLE
            if (!appOpen && !dragging && PetController.act == Act.WALK) {
                val maxX = (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0)
                params.x += PetController.direction * (2 * resources.displayMetrics.density).toInt().coerceAtLeast(2)
                if (params.x <= 0) { params.x = 0; PetController.direction = 1 }
                if (params.x >= maxX) { params.x = maxX; PetController.direction = -1 }
                windows.updateViewLayout(v, params)
            }
            handler.postDelayed(this, 30)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        goForeground()
        removePet()
        addPet()
        running = true
        return START_STICKY
    }

    private fun goForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("pet", "Floating pet", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, OverlayService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val prefs = Prefs(this)
        val note = Notification.Builder(this, "pet")
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle(prefs.petName)
            .setContentText(prefs.tr("Waan kula joogaa", "I am with you"))
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, prefs.tr("Qari", "Hide"), stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, note)
    }

    private fun addPet() {
        val prefs = Prefs(this)
        PetController.energy = prefs.energy
        val size = (prefs.petSize * resources.displayMetrics.density).toInt()
        params = WindowManager.LayoutParams(
            size, size * 11 / 10,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = resources.displayMetrics.heightPixels * 2 / 3
        }
        val pet = PetView(this, roam = false)
        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                PetController.touched(SystemClock.uptimeMillis())
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                startActivity(Intent(this@OverlayService, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("screen", "VOICE"))
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                PetController.perform(Act.SLEEP, SystemClock.uptimeMillis())
            }
        })
        var startX = 0
        var startY = 0
        var downX = 0f
        var downY = 0f
        pet.setOnTouchListener { v, e ->
            gestures.onTouchEvent(e)
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y; downX = e.rawX; downY = e.rawY
                    PetController.attention(SystemClock.uptimeMillis())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (dragging || abs(dx) > 20 || abs(dy) > 20) {
                        dragging = true
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        windows.updateViewLayout(v, params)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            true
        }
        windows.addView(pet, params)
        view = pet
        handler.post(walker)
    }

    private fun removePet() {
        handler.removeCallbacks(walker)
        view?.let { windows.removeView(it) }
        view = null
    }

    override fun onDestroy() {
        removePet()
        running = false
        super.onDestroy()
    }

    companion object {
        const val STOP = "com.kayga.livingpet.STOP"
        var running = false
        /** True while the app itself is on screen, so there are never two pets. */
        var appOpen = false
    }
}
