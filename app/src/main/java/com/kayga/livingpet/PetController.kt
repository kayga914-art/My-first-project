package com.kayga.livingpet

import kotlin.random.Random

enum class Act { IDLE, WALK, JUMP, SIT, SLEEP, PLAY, DANCE, LISTEN, THINK, TALK }
enum class Mood { NEUTRAL, HAPPY, SAD, SURPRISED }

/** One shared "mind" for the pet, used by the in-app view and the floating view. Main thread only. */
object PetController {
    var act = Act.IDLE
        private set
    var mood = Mood.HAPPY
        private set
    var since = 0L
        private set
    private var until = 0L
    private var moodUntil = 0L
    private var lastTouch = 0L
    /** 0 = calm, 1 = normal, 2 = very active */
    var energy = 1
    var direction = 1

    fun perform(a: Act, now: Long, millis: Long = defaultLength(a)) {
        act = a
        since = now
        until = if (millis == Long.MAX_VALUE) millis else now + millis
    }

    fun feel(m: Mood, now: Long, millis: Long = 6000) {
        mood = m
        moodUntil = now + millis
    }

    private fun defaultLength(a: Act) = when (a) {
        Act.SLEEP, Act.LISTEN, Act.THINK -> Long.MAX_VALUE
        Act.JUMP -> 1400L
        Act.WALK -> 4000L
        Act.DANCE, Act.PLAY -> 5000L
        else -> 3500L
    }

    fun tick(now: Long, random: Random = Random.Default) {
        if (lastTouch == 0L) lastTouch = now
        if (now > moodUntil) mood = Mood.NEUTRAL
        if (now < until) return
        // Nobody has touched the pet for a long time: it takes a nap.
        if (energy < 2 && now - lastTouch > 180_000) {
            perform(Act.SLEEP, now, 40_000)
            lastTouch = now
            return
        }
        val busy = when (energy) { 0 -> 15; 2 -> 65; else -> 40 }
        if (random.nextInt(100) >= busy) {
            perform(Act.IDLE, now, 2000L + random.nextInt(3000))
        } else {
            val next = listOf(Act.WALK, Act.WALK, Act.JUMP, Act.SIT, Act.PLAY, Act.DANCE).random(random)
            if (next == Act.WALK) direction = if (random.nextBoolean()) 1 else -1
            perform(next, now)
        }
    }

    /** A finger touched the pet: it wakes up or reacts. */
    fun touched(now: Long, random: Random = Random.Default) {
        lastTouch = now
        when {
            act == Act.SLEEP -> { feel(Mood.SURPRISED, now, 2500); perform(Act.IDLE, now, 2500) }
            random.nextInt(3) == 0 -> { feel(Mood.HAPPY, now); perform(Act.DANCE, now, 3000) }
            else -> { feel(Mood.HAPPY, now); perform(Act.JUMP, now) }
        }
    }

    fun attention(now: Long) { lastTouch = now }
}
