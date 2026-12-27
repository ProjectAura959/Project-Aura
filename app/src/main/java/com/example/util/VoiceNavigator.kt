package com.example.util

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class VoiceNavigator(context: Context) {
    private var tts: TextToSpeech? = null
    private var isReady = false

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val pl = Locale.forLanguageTag("pl-PL")
                    val res = tts?.setLanguage(pl)
                    isReady = res != TextToSpeech.LANG_MISSING_DATA &&
                        res != TextToSpeech.LANG_NOT_SUPPORTED
                    if (!isReady) {
                        tts?.language = Locale.getDefault()
                        isReady = true
                    }
                    tts?.setSpeechRate(1.02f)
                }
            }
        }
    }

    fun speak(message: String) {
        if (!isReady || message.isBlank()) return
        runCatching {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "aura_nav_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }
}
