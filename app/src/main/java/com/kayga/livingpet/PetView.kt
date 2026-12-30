package com.kayga.livingpet

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.sin

/** Animated view of the pet. In the floating window the service handles touch and movement. */
class PetView(context: Context, private val roam: Boolean) : View(context) {
    private val renderer = PetRenderer()
    private var lookX = 0f
    private var lookY = 0f
    private var lookUntil = 0L

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        PetController.tick(now)
        val p = PetController
        if (now > lookUntil) {
            val facing = p.act == Act.LISTEN || p.act == Act.TALK
            lookX = if (facing) 0f else if (p.act == Act.WALK) p.direction.toFloat() else sin(now / 1900f) * 0.7f
            lookY = if (facing) 0f else sin(now / 2700f) * 0.3f
        }
        var shift = 0f
        if (roam && p.act == Act.WALK) shift = sin((now - p.since) / 4000f * 6.283f) * width * 0.22f * p.direction
        canvas.save()
        canvas.translate(shift, 0f)
        renderer.draw(canvas, width.toFloat(), height.toFloat(), p.act, p.mood, now, now - p.since,
            p.direction, lookX, lookY)
        canvas.restore()
        postInvalidateOnAnimation()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!roam) return false
        val now = SystemClock.uptimeMillis()
        lookX = (event.x - width / 2f) / (width / 2f)
        lookY = (event.y - height / 2f) / (height / 2f)
        lookUntil = now + 1500
        if (event.action == MotionEvent.ACTION_DOWN) PetController.touched(now)
        if (event.action == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
