package com.kayga.livingpet

import kotlin.random.Random

/** Short things the floating pet says on its own. Works without internet. */
object Phrases {
    fun pick(language: String, hour: Int, battery: Int, random: Random): String {
        val so = language == "so"
        if (battery in 1..20) return if (so) "Baytarigu waa $battery%. Ma ku xiraysaa dab?" else "Battery is $battery%. Time to charge?"
        val greeting = when (hour) {
            in 5..11 -> if (so) "Subax wanaagsan!" else "Good morning!"
            in 12..17 -> if (so) "Galab wanaagsan!" else "Good afternoon!"
            in 18..21 -> if (so) "Fiid wanaagsan!" else "Good evening!"
            else -> if (so) "Weli ma jeeddaa? Hurdo waa muhiim." else "Still up? Sleep matters."
        }
        val others = if (so) listOf("Sidee tahay?", "Ila ciyaar!", "Waan ku jeedaa 👀", "Biyo ma cabtay?",
            "Laba jeer i taabo, ila hadal.", "Wax yar naso.")
        else listOf("How are you?", "Play with me!", "I see you 👀", "Had some water?",
            "Double tap to talk to me.", "Take a short break.")
        return (others + greeting).random(random)
    }
}
