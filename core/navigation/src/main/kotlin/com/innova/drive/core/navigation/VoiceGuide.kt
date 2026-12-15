package com.innova.drive.core.navigation

import android.content.Context
import android.speech.tts.TextToSpeech
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

/** Speaks guidance. Implementations must be cheap to call and never throw. */
interface VoiceGuide {
    fun speak(text: String)
    /** Stops the current phrase. */
    fun stop() {}
    /** Releases the engine (navigation ended). */
    fun shutdown()
}

/** Turkish phrase for an announcement: "300 metre sonra, sola dönün" / "Şimdi sola dönün". Pure. */
fun spokenText(a: Announcement): String? {
    val message = a.instruction.message?.trim()?.trimEnd('.')?.ifEmpty { null } ?: return null
    val lower = message.replaceFirstChar { it.lowercase(Locale.forLanguageTag("tr-TR")) }
    return when (a.band) {
        0 -> "Şimdi $lower"
        else -> "${spokenDistance(a.distanceMeters)} sonra, $lower"
    }
}

/** "300 metre", "1 kilometre", "1,5 kilometre" — rounded the way drivers expect. Pure. */
fun spokenDistance(meters: Double): String = when {
    meters < 1_000 -> "${(((meters / 50.0).roundToInt()) * 50).coerceAtLeast(50)} metre"
    else -> {
        val km = (meters / 100.0).roundToInt() / 10.0
        if (km % 1.0 == 0.0) "${km.toInt()} kilometre" else "${km.toString().replace('.', ',')} kilometre"
    }
}

/** Android TextToSpeech in Turkish; created lazily when the first phrase is spoken. */
@javax.inject.Singleton
class AndroidVoiceGuide @Inject constructor(@ApplicationContext private val context: Context) : VoiceGuide {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = ArrayDeque<String>()

    override fun speak(text: String) {
        val engine = tts ?: TextToSpeech(context) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale.forLanguageTag("tr-TR")
                while (pending.isNotEmpty()) say(pending.removeFirst())
            }
        }.also { tts = it }
        if (ready) say(text) else if (pending.size < 3) pending.addLast(text)
        engine.hashCode()
    }

    private fun say(text: String) {
        runCatching { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "innova-nav") }
    }

    override fun stop() {
        runCatching { tts?.stop() }
        pending.clear()
    }

    override fun shutdown() {
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
        ready = false
        pending.clear()
    }
}
