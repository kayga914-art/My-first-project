package com.kayga.livingpet

import android.app.Notification
import kotlin.random.Random
import java.util.Calendar
import android.widget.TextView
import android.os.PowerManager
import android.os.BatteryManager
import android.graphics.drawable.GradientDrawable
import android.graphics.Color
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
    private var bubble: TextView? = null
    private var walkStarted = 0L
    private var targetX = 0
    private var targetY = 0
    private var nextWords = 0L
    private var hideWords = 0L

    private val walker = object : Runnable {
        override fun run() {
            val v = view ?: return
            v.visibility = if (appOpen) View.GONE else View.VISIBLE
            val now = SystemClock.uptimeMillis()
            val awake = getSystemService(PowerManager::class.java).isInteractive
            if (appOpen || !awake) hideBubble()
            else {
                // The view also ticks, but this keeps the pet deciding even if a frame is not drawn.
                PetController.tick(now)
                v.invalidate()
                if (!dragging && PetController.act == Act.WALK) wander(v)
                talk(now)
            }
            handler.postDelayed(this, 30)
        }
    }

    /** Each walk goes to a new random spot, anywhere on the screen. */
    private fun wander(v: View) {
        val screen = resources.displayMetrics
        val maxX = (screen.widthPixels - params.width).coerceAtLeast(1)
        val maxY = (screen.heightPixels - params.height - (80 * screen.density).toInt()).coerceAtLeast(1)
        if (walkStarted != PetController.since) {
            walkStarted = PetController.since
            targetX = Random.nextInt(maxX)
            targetY = maxY / 8 + Random.nextInt(maxY * 7 / 8 + 1)
        }
        val step = (3 * screen.density).toInt().coerceAtLeast(2)
        val dx = targetX - params.x
        if (abs(dx) > step) PetController.direction = if (dx > 0) 1 else -1
        params.x += dx.coerceIn(-step, step)
        params.y += (targetY - params.y).coerceIn(-step, step)
        windows.updateViewLayout(v, params)
        moveBubble()
    }

    /** Now and then the pet says something without being asked. */
    private fun talk(now: Long) {
        if (bubble != null && now > hideWords) hideBubble()
        val prefs = Prefs(this)
        if (!prefs.chatty || now < nextWords || PetController.act == Act.SLEEP) return
        nextWords = now + 25_000L + Random.nextInt(25_000)
        hideWords = now + 5000
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val battery = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        showBubble(Phrases.pick(prefs.language, hour, battery, Random.Default))
        PetController.feel(Mood.HAPPY, now, 5000)
    }

    private fun showBubble(words: String) {
        hideBubble()
        val dp = resources.displayMetrics.density
        val view = TextView(this).apply {
            text = words
            setTextColor(Color.WHITE)
            textSize = 14f
            maxWidth = (200 * dp).toInt()
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply { setColor(0xFF3B2C9E.toInt()); cornerRadius = 16 * dp }
        }
        // Not touchable, and see-through enough that Android lets touches pass to the app below.
        val place = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; alpha = 0.8f }
        view.layoutParams = place
        bubble = view
        windows.addView(view, place)
        moveBubble()
    }

    private fun moveBubble() {
        val view = bubble ?: return
        val place = view.layoutParams as WindowManager.LayoutParams
        place.x = params.x
        place.y = (params.y - (48 * resources.displayMetrics.density).toInt()).coerceAtLeast(0)
        windows.updateViewLayout(view, place)
    }

    private fun hideBubble() {
        bubble?.let { windows.removeView(it) }
        bubble = null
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
        nextWords = SystemClock.uptimeMillis() + 4000
        handler.post(walker)
    }

    private fun removePet() {
        handler.removeCallbacks(walker)
        hideBubble()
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
