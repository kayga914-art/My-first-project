package com.kayga.livingpet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogicTest {
    @Test fun somaliAndEnglishCommands() {
        assertEquals(Command.Open("whatsapp"), Commands.parse("Fur WhatsApp"))
        assertEquals(Command.Open("whatsapp"), Commands.parse("open whatsapp."))
        assertEquals(Command.Torch(true), Commands.parse("shid tooshka"))
        assertEquals(Command.Torch(false), Commands.parse("flashlight off"))
        assertEquals(Command.Timer(300), Commands.parse("timer 5 daqiiqo"))
        assertEquals(Command.Timer(30), Commands.parse("set a timer for 30 seconds"))
        assertEquals(Command.Alarm(6, 30), Commands.parse("i kici 6:30"))
        assertEquals(Command.Dial("0612345678"), Commands.parse("wac 061 234 5678"))
        assertEquals(Command.Pet(Act.DANCE), Commands.parse("qoob ka ciyaar"))
        assertEquals(Command.Time, Commands.parse("Saacaddu waa imisa?"))
    }

    @Test fun ordinaryTalkIsNotACommand() {
        assertNull(Commands.parse("Maxaad ka taqaan Soomaaliya?"))
        assertNull(Commands.parse("can you help me sleep better"))
        assertNull(Commands.parse("alarm 99:99"))
    }

    @Test fun replyParsing() {
        assertEquals(Reply("Salaan!", "happy"), Reply.parse("[happy] Salaan!"))
        assertEquals(Reply("Hi", "dance", "iska warran"), Reply.parse("HEARD: iska warran\n[dance]\nHi"))
        assertEquals(Reply("Plain answer"), Reply.parse("Plain answer"))
    }

    @Test fun petMovesByItself() {
        val random = kotlin.random.Random(1)
        var walks = 0
        var last = PetController.act
        PetController.energy = 1
        PetController.perform(Act.IDLE, 100_000, 100)
        for (now in 100_000L..220_000L step 100) {
            PetController.tick(now, random)
            if (PetController.act == Act.WALK && last != Act.WALK) walks++
            last = PetController.act
        }
        org.junit.Assert.assertTrue("only $walks walks in two minutes", walks >= 5)
    }

    @Test fun petWakesWhenTouched() {
        PetController.perform(Act.SLEEP, 1000)
        PetController.touched(2000)
        assertNotEquals(Act.SLEEP, PetController.act)
    }
}
