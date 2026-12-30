package com.kayga.livingpet

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Small client for the Google Gemini Interactions API (free tier key from Google AI Studio). */
object Gemini {
    const val CHAT_MODEL = "gemini-3.8-flash"
    private const val VOICE_MODEL = "gemini-3.8-flash-tts"
    private const val URL_TEXT = "https://generativelanguage.googleapis.com/v1beta/interactions"

    private fun system(petName: String, voice: Boolean) = buildString {
        append("You are $petName, a small, warm, playful AI creature that lives on the user's phone. ")
        append("Answer in the language the user uses: Somali or English. Keep answers short unless asked for detail. ")
        append("Be honest: you are an AI, and you cannot control the phone from this conversation. ")
        append("The app itself only handles these commands: open an app, time, date, battery, flashlight, timer, alarm, dial a number, web search. ")
        append("Start every answer with one tag for your body language: [happy] [sad] [surprised] [dance] [jump] [sleep] or [neutral].")
        if (voice) append(" The user sends audio. First line must be 'HEARD: ' followed by the exact words spoken. Then the tag and your answer on new lines. Answer briefly, without markdown.")
    }

    private fun content(type: String, text: String) = JSONObject()
        .put("type", type)
        .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))

    /** history must end before the new user turn; give either text or wav audio. */
    suspend fun chat(key: String, model: String, petName: String, history: List<Message>,
                     text: String?, wav: ByteArray?): Reply {
        val input = JSONArray()
        history.takeLast(12).forEach {
            input.put(content(if (it.fromUser) "user_input" else "model_output", it.text))
        }
        val part = if (wav != null)
            JSONObject().put("type", "audio").put("mime_type", "audio/wav").put("data", Base64.encodeToString(wav, Base64.NO_WRAP))
        else
            JSONObject().put("type", "text").put("text", text.orEmpty())
        input.put(JSONObject().put("type", "user_input").put("content", JSONArray().put(part)))

        val body = JSONObject()
            .put("model", model)
            .put("system_instruction", system(petName, wav != null))
            .put("input", input)
            .put("store", false)
        val output = outputs(post(key, body), "text").joinToString("") { it.optString("text") }
        if (output.isBlank()) throw IOException("Empty answer from the AI")
        return Reply.parse(output)
    }

    /** Returns WAV audio. */
    suspend fun speak(key: String, text: String): ByteArray {
        val body = JSONObject()
            .put("model", VOICE_MODEL)
            .put("input", JSONArray().put(content("user_input", text)))
            .put("response_format", JSONObject().put("type", "audio"))
            .put("generation_config", JSONObject().put("speech_config", JSONArray().put(JSONObject().put("voice", "Kore"))))
            .put("store", false)
        val audio = outputs(post(key, body), "audio").lastOrNull() ?: throw IOException("No audio returned")
        return Base64.decode(audio.getString("data"), Base64.DEFAULT)
    }

    private fun outputs(response: JSONObject, type: String): List<JSONObject> {
        val found = mutableListOf<JSONObject>()
        val steps = response.optJSONArray("steps") ?: return found
        for (i in 0 until steps.length()) {
            val step = steps.getJSONObject(i)
            if (step.optString("type") != "model_output") continue
            val parts = step.optJSONArray("content") ?: continue
            for (j in 0 until parts.length()) {
                val p = parts.getJSONObject(j)
                if (p.optString("type") == type) found.add(p)
            }
        }
        return found
    }

    private suspend fun post(key: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val connection = URL(URL_TEXT).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = 90_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("x-goog-api-key", key)
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault(text.take(200))
                throw IOException("API $code: $message")
            }
            JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }
}
