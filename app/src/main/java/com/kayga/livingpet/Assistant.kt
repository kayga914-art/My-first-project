package com.kayga.livingpet

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One conversation shared by the chat and voice screens. */
class Assistant(private val context: Context, private val scope: CoroutineScope) {
    val prefs = Prefs(context)
    private val store = ChatStore.get(context)
    val speaker = Speaker(context)
    private val recorder = Recorder()
    private val listener = PhoneListener(context)
    val messages = mutableStateListOf<Message>()
    var busy by mutableStateOf(false)
        private set
    var listening by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    private var job: Job? = null

    init {
        if (prefs.remember) messages.addAll(store.recent())
        speaker.onDone = { PetController.perform(Act.IDLE, now(), 1500) }
    }

    private fun now() = SystemClock.uptimeMillis()

    private fun add(message: Message) {
        messages.add(message)
        if (prefs.remember) store.add(message)
    }

    fun clearHistory() {
        store.clear()
        messages.clear()
    }

    fun send(text: String, spoken: Boolean = false) {
        if (text.isBlank() || busy) return
        PetController.attention(now())
        val history = messages.toList()
        add(Message(true, text.trim()))
        val command = Commands.parse(text)
        if (command != null) {
            answer(Reply(PhoneActions.run(context, command)), spoken, move = command !is Command.Pet)
            return
        }
        val key = prefs.apiKey
        if (key.isBlank()) {
            answer(Reply(prefs.tr(
                "Su'aalaha si aan uga jawaabo, Settings > AI geli furaha Gemini (bilaash). Hadda amarrada telefoonka waan fuliyaa.",
                "To answer questions, add a free Gemini key in Settings > AI. Phone commands already work.")), spoken)
            return
        }
        ask(spoken) { Gemini.chat(key, prefs.model, prefs.petName, history, text.trim(), null) }
    }

    private fun ask(spoken: Boolean, request: suspend () -> Reply) {
        busy = true
        status = prefs.tr("Waan fikirayaa…", "Thinking…")
        PetController.perform(Act.THINK, now())
        job = scope.launch {
            try {
                val reply = request()
                // A phone command said out loud is carried out too.
                val command = if (reply.heard.isNotBlank()) Commands.parse(reply.heard) else null
                if (command != null) answer(Reply(PhoneActions.run(context, command), heard = reply.heard), spoken, move = command !is Command.Pet)
                else answer(reply, spoken)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e.message ?: e.javaClass.simpleName)
            } finally {
                busy = false
            }
        }
    }

    private fun fail(reason: String) {
        status = prefs.tr("Khalad: ", "Error: ") + reason
        PetController.feel(Mood.SAD, now())
        PetController.perform(Act.IDLE, now(), 3000)
    }

    private fun answer(reply: Reply, spoken: Boolean, move: Boolean = true) {
        status = ""
        if (reply.heard.isNotBlank()) add(Message(true, reply.heard))
        add(Message(false, reply.text))
        if (move) {
            val t = now()
            when (reply.tag) {
                "happy" -> PetController.feel(Mood.HAPPY, t)
                "sad" -> PetController.feel(Mood.SAD, t)
                "surprised" -> PetController.feel(Mood.SURPRISED, t)
            }
            val length = (reply.text.length * 60L).coerceIn(1500L, 20_000L)
            when (reply.tag) {
                "dance" -> PetController.perform(Act.DANCE, t)
                "jump" -> PetController.perform(Act.JUMP, t)
                "sleep" -> PetController.perform(Act.SLEEP, t, 8000)
                else -> PetController.perform(Act.TALK, t, length)
            }
        }
        if (spoken && prefs.speak) say(reply.text)
    }

    private fun say(text: String) {
        scope.launch {
            try {
                val key = prefs.apiKey
                if (key.isNotBlank() && prefs.cloudVoice) {
                    val audio = runCatching { Gemini.speak(key, text) }
                    audio.getOrNull()?.let {
                        speaker.playWav(it)
                        PetController.perform(Act.TALK, now(), 30_000)
                        return@launch
                    }
                    status = prefs.tr("Codka AI ma shaqayn: ", "AI voice failed: ") + audio.exceptionOrNull()?.message
                }
                if (!speaker.sayWithPhone(text, prefs.language)) {
                    status = prefs.tr("Telefoonku ma haysto cod Soomaali ah. Jawaabta akhri.", "The phone has no voice for this language. Please read the answer.")
                }
            } catch (e: Exception) {
                status = e.message ?: "Voice error"
            }
        }
    }

    /** With a key the AI hears the audio itself (better for Somali); otherwise the phone recognizes it. */
    fun startListening() {
        if (busy || listening) return
        speaker.stop()
        listening = true
        status = prefs.tr("Waan ku maqlayaa…", "I am listening…")
        PetController.perform(Act.LISTEN, now())
        val key = prefs.apiKey
        if (key.isBlank()) {
            listener.listen(prefs.language,
                onText = { listening = false; status = ""; send(it, spoken = true) },
                onError = { listening = false; fail(it) })
            return
        }
        job = scope.launch {
            try {
                val wav = recorder.record()
                listening = false
                if (wav.size <= 44) {
                    status = ""
                    PetController.perform(Act.IDLE, now(), 1000)
                    return@launch
                }
                val history = messages.toList()
                ask(spoken = true) { Gemini.chat(key, prefs.model, prefs.petName, history, null, wav) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e.message ?: "Microphone error")
            } finally {
                listening = false
            }
        }
    }

    fun stopListening() {
        if (prefs.apiKey.isBlank()) {
            listener.stop()
            listening = false
            status = ""
            PetController.perform(Act.IDLE, now(), 1000)
        } else recorder.stopRequested = true
    }

    /** Called when the app leaves the screen: the microphone is never left on. */
    fun pause() {
        if (listening) {
            job?.cancel()
            listener.stop()
            listening = false
            status = ""
            PetController.perform(Act.IDLE, now(), 1000)
        }
        speaker.stop()
    }

    fun close() {
        listener.stop()
        speaker.close()
    }
}
