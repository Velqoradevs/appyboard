package app.appy.board

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast

/** What the voice page shows. */
class VoiceState(val listening: Boolean = false, val message: String = "Tap the microphone and speak")

/**
 * Voice-to-text through the phone's own speech service. It listens from a tap until you stop talking, never by itself.
 * AppyBoard has no internet permission; the phone's service may use the internet unless speech for the language is on the phone.
 */
class Voice(private val context: Context, private val onState: (VoiceState) -> Unit, private val onLevel: (Float) -> Unit,
            private val onWords: (String, Boolean) -> Unit) {
    private var recogniser: SpeechRecognizer? = null
    var listening = false; private set
    /** Now and then a speech service never answers its first call. */
    private val tooSlow = Runnable { if (listening) end(VoiceState(false, "That did not work. Tap to try again")) }

    fun start(language: String?) {
        stop()
        val here = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val r = if (here && !failedHere) @SuppressLint("NewApi") SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            else SpeechRecognizer.createSpeechRecognizer(context)
        val usedHere = here && !failedHere
        recogniser = r
        r.setRecognitionListener(object : RecognitionListener {
            private fun mine() = recogniser === r
            override fun onReadyForSpeech(p: Bundle?) { Background.main.removeCallbacks(tooSlow); if (mine()) onState(VoiceState(true, "Listening…")) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(db: Float) { if (mine()) onLevel(((db + 2) / 12).coerceIn(0f, 1f)) }
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { if (mine()) onState(VoiceState(true, "Writing…")) }
            override fun onEvent(type: Int, p: Bundle?) {}
            override fun onPartialResults(b: Bundle?) { best(b)?.let { if (mine()) onWords(it, false) } }
            override fun onResults(b: Bundle?) {
                if (!mine()) return
                best(b)?.let { onWords(it, true) }
                end(VoiceState(false, "Tap to go on speaking"))
            }
            override fun onError(code: Int) {
                if (!mine()) return
                // A phone may offer speech on the device without having the language: then ask its usual service.
                if (usedHere && Build.VERSION.SDK_INT >= 31 && (code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                        code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
                    failedHere = true
                    start(language)
                    return
                }
                end(VoiceState(false, explain(code)))
            }
        })
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        if (language != null) ask.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        listening = true
        onState(VoiceState(true, "Getting ready…"))
        Background.main.postDelayed(tooSlow, 7_000)
        try { r.startListening(ask) } catch (e: SecurityException) { end(VoiceState(false, "AppyBoard may not use the microphone")) }
    }

    /** Stops listening but still writes what was heard. */
    fun finish() { if (listening) recogniser?.stopListening() }

    fun stop() {
        Background.main.removeCallbacks(tooSlow)
        val r = recogniser ?: return
        recogniser = null
        listening = false
        r.cancel()
        r.destroy()
    }

    private fun end(state: VoiceState) { stop(); onLevel(0f); onState(state) }

    private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    private fun explain(code: Int) = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nothing was heard. Tap to try again"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            "Your phone's speech service needs the internet"
        SpeechRecognizer.ERROR_AUDIO -> "The microphone is not working"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech is busy. Tap to try again"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Your phone's speech service may not use the microphone"
        12, 13 -> "Your phone has no speech for this language"
        else -> "That did not work. Tap to try again"
    }

    companion object {
        private var failedHere = false
        val LANGUAGES = listOf(null to "Phone", "en-IN" to "English", "hi-IN" to "Hindi", "ur-IN" to "Urdu")
        fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        fun available(c: Context) = SpeechRecognizer.isRecognitionAvailable(c)
    }
}

/** Asks for the microphone. A keyboard has no screen of its own to ask from, so this see-through one does it. */
class MicActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (Voice.allowed(this)) finish()
        else if (state == null) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(request: Int, names: Array<out String>, results: IntArray) {
        if (results.isNotEmpty() && results[0] != PackageManager.PERMISSION_GRANTED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            Toast.makeText(this, "Allow the microphone under Permissions to use voice typing", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        finish()
    }
}
