package com.sanatanai.android.ui.common

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sanatanai.android.core.spokenChunks
import java.util.Locale

/** Reads replies out, one at a time. Use from the main thread, and [release] it when done. */
class ReadAloud(private val context: Context, private val onUnavailable: () -> Unit) {
    /** The key of the message being read, or null. */
    var speaking by mutableStateOf<Long?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var run = 0

    @Volatile
    private var lastId = ""

    fun toggle(key: Long, markdown: String) {
        if (speaking == key) return stop()
        stop()
        speaking = key
        pending = markdown
        if (ready) speakPending() else if (engine == null) start()
    }

    fun stop() {
        pending = null
        speaking = null
        lastId = ""
        engine?.stop()
    }

    fun release() {
        stop()
        engine?.shutdown()
        engine = null
        ready = false
    }

    private fun start() {
        engine = TextToSpeech(context.applicationContext) { status ->
            // Posted: the engine can answer before the constructor has returned.
            main.post {
                if (status != TextToSpeech.SUCCESS) return@post fail()
                engine?.setOnUtteranceProgressListener(listener)
                ready = true
                speakPending()
            }
        }
    }

    private fun speakPending() {
        val markdown = pending ?: return
        val tts = engine ?: return
        pending = null
        val chunks = spokenChunks(markdown, TextToSpeech.getMaxSpeechInputLength() - 1)
        if (chunks.isEmpty()) return stop()
        run++
        lastId = "$run-${chunks.lastIndex}"
        chunks.forEachIndexed { index, chunk ->
            val locale = Locale.forLanguageTag(if (chunk.hindi) "hi-IN" else "en-IN")
            if (tts.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE && chunk.hindi) return fail()
            tts.speak(chunk.text, TextToSpeech.QUEUE_ADD, null, "$run-$index")
        }
    }

    private fun fail() {
        release()
        onUnavailable()
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            main.post { if (utteranceId == lastId) speaking = null }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            main.post { if (utteranceId?.startsWith("$run-") == true) stop() }
        }
    }
}
