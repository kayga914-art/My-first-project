package com.kayga.livingpet

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.sqrt

/** Records until the speaker goes quiet, stop is requested, or 15 seconds pass. */
class Recorder {
    @Volatile var stopRequested = false

    @SuppressLint("MissingPermission")
    suspend fun record(): ByteArray = withContext(Dispatchers.IO) {
        stopRequested = false
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val input = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
        if (input.state != AudioRecord.STATE_INITIALIZED) throw IOException("Microphone is not available")
        val out = ByteArrayOutputStream()
        val chunk = ShortArray(1600) // 100 ms
        try {
            input.startRecording()
            var spoke = false
            var quiet = 0
            var total = 0
            while (!stopRequested && total < 150) {
                currentCoroutineContext().ensureActive()
                val n = input.read(chunk, 0, chunk.size)
                if (n <= 0) throw IOException("Microphone read failed")
                var sum = 0.0
                val bytes = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until n) { bytes.putShort(chunk[i]); sum += chunk[i].toDouble() * chunk[i] }
                out.write(bytes.array())
                total++
                if (sqrt(sum / n) > 900) { spoke = true; quiet = 0 } else quiet++
                if (spoke && quiet >= 15) break
                if (!spoke && total >= 80) break
            }
        } finally {
            input.release()
        }
        wav(out.toByteArray(), rate)
    }

    private fun wav(pcm: ByteArray, rate: Int): ByteArray {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        h.put("data".toByteArray()).putInt(pcm.size)
        return h.array() + pcm
    }
}

/** Speaks replies: the phone's own voice, or WAV audio from the AI. */
class Speaker(private val context: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private val tts = TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }
    private var player: MediaPlayer? = null
    var onDone: () -> Unit = {}

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { onDone.invoke() }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { onDone.invoke() }
        })
    }

    /** False when the phone has no voice for this language. */
    suspend fun sayWithPhone(text: String, language: String): Boolean {
        if (!ready.await()) return false
        val locale = if (language == "so") Locale("so", "SO") else Locale.US
        if (tts.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) return false
        tts.language = locale
        return tts.speak(text.take(3900), TextToSpeech.QUEUE_FLUSH, null, "pet") == TextToSpeech.SUCCESS
    }

    fun playWav(bytes: ByteArray) {
        stop()
        val file = File(context.cacheDir, "reply.wav").apply { writeBytes(bytes) }
        player = MediaPlayer().apply {
            setDataSource(file.path)
            setOnCompletionListener { onDone() }
            prepare()
            start()
        }
    }

    fun stop() {
        tts.stop()
        player?.release()
        player = null
    }

    fun close() {
        stop()
        tts.shutdown()
    }
}

/** The phone's speech recognizer, used when no AI key is set. Call from the main thread. */
class PhoneListener(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    fun listen(language: String, onText: (String) -> Unit, onError: (String) -> Unit) {
        stop()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition is not installed")
            return
        }
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (text.isNullOrBlank()) onError("Nothing heard") else onText(text)
            }
            override fun onError(error: Int) { onError("Speech error $error") }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (language == "so") "so-SO" else "en-US"))
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
    }
}
