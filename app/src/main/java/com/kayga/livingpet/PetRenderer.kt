package com.kayga.livingpet

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Draws the creature with shading for a soft 3D look. Design space is 200 x 220. */
class PetRenderer {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val body = RadialGradient(78f, 92f, 110f,
        intArrayOf(0xFFC9B8FF.toInt(), 0xFF7D6BFF.toInt(), 0xFF3B2C9E.toInt()),
        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    private val belly = RadialGradient(100f, 150f, 40f, 0x99BDF4FF.toInt(), 0x00BDF4FF, Shader.TileMode.CLAMP)
    private val ear = LinearGradient(0f, 30f, 0f, 100f, 0xFF4FE3FF.toInt(), 0xFF6C55E8.toInt(), Shader.TileMode.CLAMP)
    private val glow = RadialGradient(0f, 0f, 16f, 0xFF9FF8FF.toInt(), 0x009FF8FF, Shader.TileMode.CLAMP)
    private val eye = RadialGradient(0f, -4f, 22f, 0xFFE6FFFF.toInt(), 0xFF39C8F5.toInt(), Shader.TileMode.CLAMP)

    /** lookX / lookY are between -1 and 1. */
    fun draw(c: Canvas, width: Float, height: Float, act: Act, mood: Mood, ms: Long, actMs: Long,
             direction: Int, lookX: Float, lookY: Float) {
        val s = minOf(width / 200f, height / 220f)
        c.save()
        c.translate((width - 200f * s) / 2f, height - 220f * s)
        c.scale(s, s)

        val t = ms / 1000f
        val a = actMs / 1000f
        var hop = 0f
        var tilt = 0f
        var squash = sin(t * 2.2f) * 0.018f
        var drop = 0f
        var step = 0f
        when (act) {
            Act.WALK -> { step = sin(a * 9f); hop = abs(step) * 6f; tilt = 4f * direction }
            Act.JUMP -> { val p = (a / 0.7f) % 1f; hop = sin(p * PI.toFloat()) * 34f; squash = if (p < 0.12f) -0.12f else 0.05f }
            Act.SIT -> { drop = 9f; squash = -0.08f }
            Act.SLEEP -> { drop = 12f; squash = -0.12f + sin(t * 1.4f) * 0.03f; tilt = 6f }
            Act.DANCE -> { tilt = sin(a * 7f) * 13f; hop = abs(sin(a * 7f)) * 14f; step = sin(a * 14f) }
            Act.PLAY -> { hop = abs(sin(a * 5f)) * 10f; tilt = sin(a * 3f) * 6f }
            Act.LISTEN -> { tilt = 5f; squash = 0.04f }
            Act.THINK -> { tilt = -7f }
            else -> {}
        }

        // Ground shadow
        fill.shader = null
        fill.color = 0x40000000
        val sw = 52f - hop * 0.6f
        c.drawOval(100f - sw, 204f, 100f + sw, 216f, fill)

        c.translate(0f, drop - hop)
        c.rotate(tilt, 100f, 190f)
        c.scale(1f - squash, 1f + squash, 100f, 200f)

        drawTail(c, t, act, mood, direction)

        // Feet
        fill.color = 0xFF4A39B8.toInt()
        c.drawOval(62f, 188f - maxOf(0f, step) * 9f, 94f, 207f - maxOf(0f, step) * 9f, fill)
        c.drawOval(106f, 188f - maxOf(0f, -step) * 9f, 138f, 207f - maxOf(0f, -step) * 9f, fill)

        val earBase = when {
            act == Act.SLEEP || mood == Mood.SAD -> 68f
            act == Act.LISTEN || mood == Mood.SURPRISED -> 10f
            else -> 30f
        }
        val wiggle = sin(t * 3f) * 5f
        drawEar(c, 68f, -(earBase + wiggle))
        drawEar(c, 132f, earBase - wiggle)

        // Body
        fill.color = -1
        fill.shader = body
        path.reset()
        path.moveTo(100f, 66f)
        path.cubicTo(150f, 66f, 168f, 108f, 168f, 144f)
        path.cubicTo(168f, 184f, 140f, 202f, 100f, 202f)
        path.cubicTo(60f, 202f, 32f, 184f, 32f, 144f)
        path.cubicTo(32f, 108f, 50f, 66f, 100f, 66f)
        c.drawPath(path, fill)
        fill.shader = belly
        c.drawOval(64f, 148f, 136f, 196f, fill)
        fill.shader = null
        fill.color = 0x55FFFFFF
        c.drawOval(62f, 80f, 98f, 96f, fill)

        // Paws
        val wave = if (act == Act.DANCE || act == Act.PLAY) sin(a * 10f) * 14f else 0f
        fill.color = 0xFF6A57E0.toInt()
        c.drawOval(30f, 150f - wave, 50f, 176f - wave, fill)
        c.drawOval(150f, 150f + wave, 170f, 176f + wave, fill)

        drawFace(c, t, a, act, mood, lookX, lookY)

        if (act == Act.PLAY) {
            fill.color = 0xFFFFD86B.toInt()
            c.drawCircle(100f + sin(a * 4f) * 78f, 182f - abs(sin(a * 6f)) * 60f, 12f, fill)
        }
        c.restore()

        // Floating symbols are drawn without body tilt
        if (act == Act.SLEEP || act == Act.THINK) {
            c.save()
            c.translate((width - 200f * s) / 2f, height - 220f * s)
            c.scale(s, s)
            fill.color = 0xFFBFEFFF.toInt()
            if (act == Act.SLEEP) {
                for (i in 0..2) {
                    val p = (t * 0.4f + i / 3f) % 1f
                    fill.textSize = 14f + p * 14f
                    c.drawText("z", 140f + p * 30f, 80f - p * 55f, fill)
                }
            } else {
                for (i in 0..2) c.drawCircle(140f + i * 14f, 55f - i * 7f - abs(sin(t * 4f + i)) * 5f, 3f + i * 1.5f, fill)
            }
            c.restore()
        }
    }

    private fun drawEar(c: Canvas, x: Float, angle: Float) {
        c.save()
        c.rotate(angle, x, 92f)
        fill.color = -1
        fill.shader = ear
        path.reset()
        path.moveTo(x - 13f, 92f)
        path.cubicTo(x - 30f, 62f, x - 14f, 36f, x, 24f)
        path.cubicTo(x + 14f, 36f, x + 30f, 62f, x + 13f, 92f)
        path.close()
        c.drawPath(path, fill)
        drawGlow(c, x, 26f)
        c.restore()
    }

    private fun drawGlow(c: Canvas, x: Float, y: Float) {
        c.save()
        c.translate(x, y)
        fill.color = -1
        fill.shader = glow
        c.drawCircle(0f, 0f, 16f, fill)
        fill.shader = null
        c.restore()
    }

    private fun drawTail(c: Canvas, t: Float, act: Act, mood: Mood, direction: Int) {
        val speed = when { act == Act.SLEEP -> 0.8f; mood == Mood.HAPPY || act == Act.DANCE -> 9f; else -> 2.5f }
        val swing = sin(t * speed) * 16f
        val side = if (act == Act.WALK) -direction.toFloat() else 1f
        val tipX = 100f + side * (88f + swing * 0.3f)
        val tipY = 134f + swing
        line.color = 0xFF5B47D6.toInt()
        line.strokeWidth = 14f
        path.reset()
        path.moveTo(100f + side * 46f, 178f)
        path.quadTo(100f + side * 96f, 190f, tipX, tipY)
        c.drawPath(path, line)
        drawGlow(c, tipX, tipY)
    }

    private fun drawFace(c: Canvas, t: Float, a: Float, act: Act, mood: Mood, lookX: Float, lookY: Float) {
        val blinking = (t % 3.7f) < 0.14f
        val closed = act == Act.SLEEP || blinking
        for (x in floatArrayOf(74f, 126f)) {
            if (closed) {
                line.color = 0xFF17123D.toInt()
                line.strokeWidth = 4f
                c.drawArc(RectF(x - 16f, 116f, x + 16f, 134f), 15f, 150f, false, line)
                continue
            }
            val r = if (mood == Mood.SURPRISED) 23f else 20f
            c.save()
            c.translate(x, 126f)
            fill.color = -1
            fill.shader = eye
            c.drawOval(-r, -r - 4f, r, r + 4f, fill)
            fill.shader = null
            var px = lookX.coerceIn(-1f, 1f) * 6f
            var py = lookY.coerceIn(-1f, 1f) * 6f
            if (act == Act.THINK) { px = 5f; py = -7f }
            fill.color = 0xFF130E36.toInt()
            val pr = if (mood == Mood.SURPRISED) 8f else 11.5f
            c.drawCircle(px, py, pr, fill)
            fill.color = -1
            c.drawCircle(px - 4f, py - 5f, 4.5f, fill)
            c.drawCircle(px + 4f, py + 4f, 2f, fill)
            c.restore()
            if (mood == Mood.SAD) {
                line.color = 0xFF2A1F78.toInt()
                line.strokeWidth = 4f
                val inner = if (x < 100f) 1f else -1f
                c.drawLine(x - inner * 17f, 102f, x + inner * 13f, 93f, line)
            }
        }
        // Cheeks
        fill.color = 0x66FF7AD9
        c.drawOval(46f, 146f, 66f, 156f, fill)
        c.drawOval(134f, 146f, 154f, 156f, fill)

        line.color = 0xFF17123D.toInt()
        line.strokeWidth = 3.5f
        fill.color = 0xFF2B1456.toInt()
        when {
            act == Act.TALK -> { val open = 3f + abs(sin(a * 11f)) * 10f; c.drawOval(90f, 155f - open / 2, 110f, 155f + open, fill) }
            mood == Mood.SURPRISED -> c.drawOval(93f, 150f, 107f, 167f, fill)
            mood == Mood.SAD -> c.drawArc(RectF(87f, 156f, 113f, 172f), 200f, 140f, false, line)
            mood == Mood.HAPPY && act != Act.SLEEP -> c.drawArc(RectF(84f, 136f, 116f, 168f), 20f, 140f, true, fill)
            else -> c.drawArc(RectF(88f, 143f, 112f, 161f), 30f, 120f, false, line)
        }
    }
}
