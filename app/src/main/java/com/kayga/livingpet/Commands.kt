package com.kayga.livingpet

/** Phone and pet commands understood without the internet, in Somali and English. */
sealed class Command {
    data class Open(val app: String) : Command()
    data class Timer(val seconds: Int) : Command()
    data class Alarm(val hour: Int, val minute: Int) : Command()
    data class Dial(val number: String) : Command()
    data class Search(val query: String) : Command()
    data class Torch(val on: Boolean) : Command()
    data class Pet(val act: Act) : Command()
    object Time : Command()
    object Date : Command()
    object Battery : Command()
}

object Commands {
    private val pets = listOf(
        Act.DANCE to Regex("(dance|qoob ?ka ?ciyaar|niikso)"),
        Act.JUMP to Regex("(jump|bood)"),
        Act.SIT to Regex("(sit|sit down|fadhiiso)"),
        Act.SLEEP to Regex("(sleep|go to sleep|seexo|hurud)"),
        Act.WALK to Regex("(walk|soco)"),
        Act.PLAY to Regex("(play|ciyaar)"),
        Act.IDLE to Regex("(wake up|kac|toos)")
    )

    fun parse(input: String): Command? {
        var s = input.lowercase().trim().trimEnd('.', '!', '?').trim()
        s = s.removePrefix("please ").removePrefix("fadlan ").trim()

        pets.firstOrNull { it.second.matches(s) }?.let { return Command.Pet(it.first) }

        if (Regex("(what time is it|what is the time|time|saacaddu waa imisa|saacada waa imisa|waqtiga)").matches(s)) return Command.Time
        if (Regex("(what is the date|what's the date|date|taariikhda|maanta waa maxay taariikhdu)").matches(s)) return Command.Date
        if (Regex("(battery|battery level|baytari|batteriga|beytariga)").matches(s)) return Command.Battery
        if (Regex("(flashlight on|torch on|turn on the (flashlight|torch)|shid (toosh|tooshka)|toosh shid|tooshka shid)").matches(s)) return Command.Torch(true)
        if (Regex("(flashlight off|torch off|turn off the (flashlight|torch)|dami (toosh|tooshka)|toosh dami|tooshka dami)").matches(s)) return Command.Torch(false)

        Regex("(?:set (?:a )?timer (?:for )?|timer |saacad tiri )(\\d{1,3}) ?(seconds?|minutes?|ilbiriqsi|daqiiqo|daqiiqadood)?").matchEntire(s)?.let {
            val n = it.groupValues[1].toInt()
            val unit = it.groupValues[2]
            val seconds = if (unit.startsWith("second") || unit == "ilbiriqsi") n else n * 60
            return if (seconds > 0) Command.Timer(seconds) else null
        }
        Regex("(?:set (?:an )?alarm (?:for |at )?|alarm |digniin |i kici )(\\d{1,2})[:.](\\d{2})").matchEntire(s)?.let {
            val h = it.groupValues[1].toInt()
            val m = it.groupValues[2].toInt()
            return if (h < 24 && m < 60) Command.Alarm(h, m) else null
        }
        Regex("(?:call|dial|wac) (\\+?[0-9][0-9 ]{2,17})").matchEntire(s)?.let {
            return Command.Dial(it.groupValues[1].replace(" ", ""))
        }
        Regex("(?:search for|search|google|raadi|iga raadi) (.+)").matchEntire(s)?.let { return Command.Search(it.groupValues[1]) }
        Regex("(?:open|fur|ii fur) ([a-z0-9 ]{2,30})").matchEntire(s)?.let { return Command.Open(it.groupValues[1].trim()) }
        return null
    }
}
