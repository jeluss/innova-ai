package com.innova.drive.core.navigation

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Speaks guidance. Implementations must be cheap to call and never throw. */
interface VoiceGuide {
    fun speak(text: String)
    /** Stops the current phrase. */
    fun stop() {}
    /** Releases the engine (navigation ended). */
    fun shutdown()

    /** Turkish voices the TTS engine offers, best first (empty until the engine is ready / none installed). */
    fun voices(): List<TtsVoice> = emptyList()

    /** Name of the voice in use, null = engine default (or not ready yet). */
    val selectedVoice: StateFlow<String?> get() = NoVoice

    /** Uses the voice [name] (one of [voices]); null = automatic best choice. */
    fun selectVoice(name: String?) {}
}

private val NoVoice: StateFlow<String?> = MutableStateFlow(null)

/** A TTS voice as far as INNOVA cares (from [android.speech.tts.Voice]). */
data class TtsVoice(
    val name: String,
    /** BCP-47 tag, e.g. "tr-TR". */
    val locale: String,
    /** Voice.QUALITY_VERY_LOW (100) … Voice.QUALITY_VERY_HIGH (500). */
    val quality: Int,
    /** Voice.LATENCY_VERY_LOW (100) … Voice.LATENCY_VERY_HIGH (500). */
    val latency: Int,
    val requiresNetwork: Boolean,
    /** Voice data not downloaded yet (TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED). */
    val notInstalled: Boolean,
)

/**
 * Picks the most natural Turkish voice: Turkish only (Turkey first), installed, network voices only when online;
 * then highest quality, then lowest latency, then an on-device voice over a network one. Pure, unit tested.
 */
object VoiceRanking {
    private fun turkish(tag: String) = tag.lowercase(Locale.ROOT).let { it == "tr" || it.startsWith("tr-") || it.startsWith("tr_") }
    private fun turkey(tag: String) = tag.lowercase(Locale.ROOT).replace('_', '-') == "tr-tr"

    fun rank(voices: List<TtsVoice>, online: Boolean): List<TtsVoice> = voices
        .filter { turkish(it.locale) && !it.notInstalled && (online || !it.requiresNetwork) }
        .sortedWith(
            compareByDescending<TtsVoice> { turkey(it.locale) }
                .thenByDescending { it.quality }
                .thenBy { it.latency }
                .thenBy { it.requiresNetwork }
                .thenBy { it.name },
        )

    fun best(voices: List<TtsVoice>, online: Boolean): TtsVoice? = rank(voices, online).firstOrNull()
}

/** Turkish phrase for an announcement ([SpokenPhrases]): "300 metre sonra, sola dönün" / "Şimdi sola dönün". Pure. */
fun spokenText(a: Announcement): String? = SpokenPhrases.announcement(a)

/** "300 metre", "1 kilometre", "1,5 kilometre" — display form (speech uses [SpokenPhrases.distance]). Pure. */
fun spokenDistance(meters: Double): String = when {
    meters < 1_000 -> "${(((meters / 50.0).roundToInt()) * 50).coerceAtLeast(50)} metre"
    else -> {
        val km = (meters / 100.0).roundToInt() / 10.0
        if (km % 1.0 == 0.0) "${km.toInt()} kilometre" else "${km.toString().replace('.', ',')} kilometre"
    }
}

/**
 * Android TextToSpeech in Turkish, created lazily when the first phrase is spoken. Prefers Google's engine (the system
 * falls back to the default one when it is missing) and its best Turkish voice ([VoiceRanking]); speaks as navigation
 * guidance (`USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`) with transient "may duck" audio focus, so music gets quieter instead
 * of stopping, and gives the focus back when the phrase ends.
 */
@javax.inject.Singleton
class AndroidVoiceGuide @Inject constructor(@ApplicationContext private val context: Context) : VoiceGuide {
    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    private val pending = ArrayDeque<String>()
    private var chosen: String? = null
    /** Connectivity the current voice was picked for; a change re-picks it (a network voice stalls without internet). */
    private var pickedOnline: Boolean? = null
    private var utterances = 0L
    @Volatile private var latest: String? = null
    private val _selected = MutableStateFlow<String?>(null)
    override val selectedVoice: StateFlow<String?> = _selected.asStateFlow()

    private val audio: AudioManager? get() = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(false)
        .build()

    @Synchronized
    override fun speak(text: String) {
        if (tts == null) {
            tts = runCatching { TextToSpeech(context, { status -> onInit(status) }, GOOGLE_TTS) }.getOrNull()
        }
        if (ready) say(text) else if (pending.size < 3) pending.addLast(text)
    }

    @Synchronized
    private fun onInit(status: Int) {
        val engine = tts ?: return
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        runCatching {
            engine.language = TURKISH
            engine.setAudioAttributes(attributes)
            engine.setSpeechRate(SPEECH_RATE)
            engine.setPitch(1.0f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) = ended(utteranceId)
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = ended(utteranceId)
                override fun onError(utteranceId: String?, errorCode: Int) = ended(utteranceId)
                override fun onStop(utteranceId: String?, interrupted: Boolean) = ended(utteranceId)
            })
        }
        applyVoice()
        while (pending.isNotEmpty()) say(pending.removeFirst())
    }

    private fun applyVoice() {
        val engine = tts ?: return
        val all = voices()
        val online = online()
        pickedOnline = online
        // A chosen network voice is used only while online; offline the best on-device voice speaks instead.
        val pick = chosen?.let { n -> all.firstOrNull { it.name == n && (online || !it.requiresNetwork) } } ?: VoiceRanking.best(all, online)
        val voice = pick?.let { p -> runCatching { engine.voices?.firstOrNull { it.name == p.name } }.getOrNull() }
        if (voice != null && runCatching { engine.setVoice(voice) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS) {
            _selected.value = voice.name
        } else {
            _selected.value = runCatching { engine.voice?.name }.getOrNull()
        }
    }

    override fun voices(): List<TtsVoice> {
        val engine = tts?.takeIf { ready } ?: return emptyList()
        val list = runCatching { engine.voices?.toList() }.getOrNull().orEmpty().map { v ->
            TtsVoice(
                name = v.name,
                locale = v.locale.toLanguageTag(),
                quality = v.quality,
                latency = v.latency,
                requiresNetwork = v.isNetworkConnectionRequired,
                notInstalled = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in v.features.orEmpty(),
            )
        }
        return VoiceRanking.rank(list, online = true)
    }

    @Synchronized
    override fun selectVoice(name: String?) {
        chosen = name
        if (ready) applyVoice()
    }

    private fun online(): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    private fun say(text: String) {
        runCatching { if (pickedOnline != null && pickedOnline != online()) applyVoice() }
        runCatching {
            val id = "$UTTERANCE-${++utterances}"
            latest = id
            audio?.requestAudioFocus(focus)
            val r = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            if (r != TextToSpeech.SUCCESS) release()
        }
    }

    /** A phrase ended; the focus goes back only when it was the latest one (a flushed phrase must not end the next). */
    private fun ended(id: String?) {
        if (id == latest) release()
    }

    private fun release() {
        runCatching { audio?.abandonAudioFocusRequest(focus) }
    }

    @Synchronized
    override fun stop() {
        runCatching { tts?.stop() }
        pending.clear()
        release()
    }

    @Synchronized
    override fun shutdown() {
        runCatching { tts?.stop(); tts?.shutdown() }
        release()
        tts = null
        ready = false
        pending.clear()
    }

    companion object {
        const val GOOGLE_TTS = "com.google.android.tts"
        const val SPEECH_RATE = 0.97f
        private const val UTTERANCE = "innova-nav"
        private val TURKISH: Locale = Locale.forLanguageTag("tr-TR")
    }
}
