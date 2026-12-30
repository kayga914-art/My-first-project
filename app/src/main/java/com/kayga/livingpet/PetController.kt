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
        Act.LISTEN, Act.THINK -> Long.MAX_VALUE
        Act.SLEEP -> 60_000L
        Act.JUMP -> 1400L
        Act.WALK -> 4000L
        Act.DANCE, Act.PLAY -> 5000L
        else -> 3500L
    }

    fun tick(now: Long, random: Random = Random.Default) {
        if (lastTouch == 0L) lastTouch = now
        if (now > moodUntil) mood = Mood.NEUTRAL
        if (now < until) return
        // Left alone for a long time: a short nap, then back to playing.
        if (energy < 2 && now - lastTouch > 420_000) {
            perform(Act.SLEEP, now, 20_000)
            lastTouch = now
            return
        }
        val busy = when (energy) { 0 -> 35; 2 -> 95; else -> 80 }
        // Always rest a moment between two activities.
        if (act != Act.IDLE || random.nextInt(100) >= busy) {
            perform(Act.IDLE, now, if (energy == 0) 3000L + random.nextInt(3000) else 700L + random.nextInt(900))
        } else {
            val next = listOf(Act.WALK, Act.WALK, Act.WALK, Act.WALK, Act.WALK, Act.WALK, Act.JUMP, Act.DANCE, Act.PLAY, Act.SIT).random(random)
            if (next == Act.WALK) direction = if (random.nextBoolean()) 1 else -1
            if (next == Act.DANCE || next == Act.PLAY || next == Act.JUMP) feel(Mood.HAPPY, now, 4000)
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
