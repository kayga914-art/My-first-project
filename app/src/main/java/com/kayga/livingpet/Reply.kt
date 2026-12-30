package com.kayga.livingpet

/** What the AI answered: the words, the pet's reaction, and (for voice) what it heard. */
data class Reply(val text: String, val tag: String = "", val heard: String = "") {
    companion object {
        private val TAG = Regex("\\[(happy|sad|surprised|dance|jump|sleep|neutral)]", RegexOption.IGNORE_CASE)

        fun parse(raw: String): Reply {
            var rest = raw.trim()
            var heard = ""
            if (rest.startsWith("HEARD:", ignoreCase = true)) {
                heard = rest.substringBefore('\n').substring(6).trim()
                rest = rest.substringAfter('\n', "").trim()
            }
            val tag = TAG.find(rest)?.groupValues?.get(1)?.lowercase() ?: ""
            return Reply(TAG.replace(rest, "").trim(), tag, heard)
        }
    }
}
