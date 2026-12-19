package com.fersaiyan.cyanbridge.grum

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.Toast
import com.fersaiyan.cyanbridge.ai.questions.AssistantSpeaker
import com.fersaiyan.cyanbridge.shared.eye.GrumEyeScript
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * "헤이 구름" — the owner calls and she answers (owner 2026-12-18: "헤이 구름 부르면 응답하게").
 *
 * The glasses' own wake word ("Hey Cyan") lives in firmware; this is the app's own call in the owner's words:
 * while the toggle is **on** the phone microphone listens in short windows; "헤이 구름" / "구름아" → a beep and
 * 구름이's "응, 구름아" → the eye's continuous talk starts (look → answer → listen for follow-ups).
 *
 * Guards: only runs while the toggle is on; stays quiet while the eye is already talking (one microphone user at a
 * time); restarts after silence/errors with a small backoff; stops itself after repeated recognizer errors; needs
 * RECORD_AUDIO (asked by the home, not here). Bluetooth audio is untouched — nothing is routed or opened.
 */
object GrumWake {
    private const val TAG = "GrumWake"
    private const val PREFS = "grum_wake"
    private const val KEY_ON = "on"
    private const val LISTEN_TIMEOUT_MS = 9_000L
    private const val MAX_STRAIGHT_ERRORS = 5

    data class WakeState(
        val enabled: Boolean = false,
        val listening: Boolean = false,
        val lastHeard: String? = null,
        val triggers: Int = 0,
        val errorCode: Int = 0,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(WakeState())
    val state: StateFlow<WakeState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loop: Job? = null
    private var recognizer: SpeechRecognizer? = null
    private var speaker: AssistantSpeaker? = null

    private enum class Kind { TEXT, SILENCE, ERROR }
    private data class Heard(val kind: Kind, val text: String = "", val code: Int = 0)

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    /** Reads the saved toggle back when the screen opens. */
    fun refresh(context: Context) {
        val on = isEnabled(context)
        _state.value = _state.value.copy(enabled = on)
        if (on && loop?.isActive != true) startLoop(context.applicationContext)
    }

    fun setEnabled(context: Context, on: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        _state.value = _state.value.copy(enabled = on, message = null, errorCode = 0, listening = false)
        if (on) startLoop(app) else stopLoop()
        Toast.makeText(app, if (on) "헤이 구름 — 부르면 대답해요" else "헤이 구름 꺼짐", Toast.LENGTH_SHORT).show()
    }

    /** Called when the Activity is going away for good. */
    fun shutdown() {
        stopLoop()
    }

    /**
     * 1.0.27 (CyanBridge v2.6.1 — glasses question first): the eye needs the microphone right now.
     * The waiting listener lets go at once; the loop itself resumes once the eye is done ([GrumEye.isTalking]).
     */
    fun yieldToEye() {
        runCatching { recognizer?.cancel() }
        _state.value = _state.value.copy(listening = false)
    }

    private fun startLoop(app: Context) {
        if (loop?.isActive == true) return
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _state.value = _state.value.copy(
                enabled = false,
                message = "헤이 구름을 쓰려면 마이크 권한이 필요해요.",
                errorCode = -3,
            )
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, false).apply()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            _state.value = _state.value.copy(
                enabled = false,
                message = "이 폰에는 음성 인식이 없어요.",
                errorCode = -1,
            )
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, false).apply()
            return
        }
        loop = scope.launch { runLoop(app) }
    }

    private fun stopLoop() {
        loop?.cancel()
        loop = null
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        _state.value = _state.value.copy(listening = false)
    }

    private var useOnDevice = true

    private fun ensureRecognizer(app: Context): SpeechRecognizer? {
        recognizer?.let { return it }
        // On-device recognition (Android 13+) answers without a network round trip; if it cannot do Korean the usual one is used.
        val onDevice = useOnDevice && android.os.Build.VERSION.SDK_INT >= 33 &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false)
        if (onDevice) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(app) }
                .onSuccess { recognizer = it; Log.i(TAG, "using on-device recognizer"); return it }
                .onFailure { useOnDevice = false }
        }
        return runCatching { SpeechRecognizer.createSpeechRecognizer(app) }
            .onFailure { Log.w(TAG, "recognizer create failed: ${it.javaClass.simpleName}") }
            .getOrNull()
            ?.also { recognizer = it }
    }

    private fun intent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
    }

    private suspend fun runLoop(app: Context) {
        var straightErrors = 0
        while (scope.isActive && _state.value.enabled) {
            // One microphone user at a time: while 구름이 is looking/talking, this listener waits.
            // 1.0.27 (MentraOS PR #3523 habit): wake up quickly when she is done instead of a long fixed nap.
            if (GrumEye.isTalking() || com.fersaiyan.cyanbridge.ai.live.GeminiLiveForegroundService.sessionRunning) {
                _state.value = _state.value.copy(listening = false)
                delay(200)
                continue
            }
            _state.value = _state.value.copy(listening = true)
            val heard = listenOnce(app)
            _state.value = _state.value.copy(listening = false)
            if (!_state.value.enabled) break
            when (heard.kind) {
                Kind.TEXT -> {
                    straightErrors = 0
                    val text = heard.text.trim()
                    if (text.isNotEmpty()) _state.value = _state.value.copy(lastHeard = text)
                    if (text.isNotEmpty()) Log.i(TAG, "heard: $text")
                    if (GrumEyeScript.isWakeWord(text)) {
                        _state.value = _state.value.copy(triggers = _state.value.triggers + 1, message = null)
                        Log.i(TAG, "wake word heard")
                        answerTheCall(app)
                    } else {
                        delay(30)
                    }
                }
                Kind.SILENCE -> {
                    straightErrors = 0
                    delay(30)
                }
                Kind.ERROR -> {
                    straightErrors += 1
                    _state.value = _state.value.copy(errorCode = heard.code)
                    Log.w(TAG, "wake listen error ${heard.code}")
                    if (heard.code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        _state.value = _state.value.copy(
                            enabled = false,
                            message = "마이크 권한이 막혀 있어요.",
                        )
                        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, false).apply()
                        break
                    }
                    if (heard.code == 12 || heard.code == 13) {
                        // 12/13: the on-device engine has no Korean: go back to the usual recognizer.
                        useOnDevice = false
                        runCatching { recognizer?.destroy() }
                        recognizer = null
                        straightErrors = 0
                        continue
                    }
                    else if (heard.code == SpeechRecognizer.ERROR_SERVER_DISCONNECTED) {
                        // The phone's speech service dropped this recognizer: a new one is needed, and a calmer retry.
                        runCatching { recognizer?.destroy() }
                        recognizer = null
                        delay(1_000)
                    } else if (heard.code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        runCatching { recognizer?.cancel() }
                        delay(500)
                    } else {
                        delay(if (straightErrors > 2) 800 else 250)
                    }
                    if (straightErrors >= MAX_STRAIGHT_ERRORS) {
                        // Something in the phone keeps refusing: stop quietening the screen and tell why.
                        _state.value = _state.value.copy(
                            enabled = false,
                            message = "음성 인식이 계속 막혀서 헤이 구름을 잠시 껐어요 (${heard.code}).",
                        )
                        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, false).apply()
                        break
                    }
                }
            }
        }
        _state.value = _state.value.copy(listening = false)
    }

    /** Who answers, and what happens next: a beep, 구름이's "응, 구름아", then the eye's continuous talk. */
    private fun answerTheCall(app: Context) {
        // The wake listener lets go of the microphone at once so the talk can open it without waiting.
        runCatching { recognizer?.cancel() }
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
            scope.launch {
                delay(260)
                runCatching { tone.release() }
            }
        }.onFailure { Log.w(TAG, "tone failed: ${it.javaClass.simpleName}") }
        scope.launch {
            if (GrumEye.isTalking()) return@launch
            // Fast road first: Gemini Live as 구름이 (voice both ways, the server keeps memory and tools).
            if (startLiveCall(app)) return@launch
            // No spoken cue: the beep says "I hear you", and the microphone opens at once so nothing is missed or delayed.
            delay(30)
            // Voice only: she listens and talks; the camera opens when asked ("이거 보여?") or by the button.
            GrumEye.startConversation(app, look = false)
        }
    }

    /** Opens Gemini Live as 구름이 when the 구름 server is the active AI; false = use the photo talk instead. */
    private fun startLiveCall(app: Context): Boolean {
        if (!com.fersaiyan.cyanbridge.ai.live.GrumLive.active(app) || !GrumAiMode.liveUsesGrum(app)) return false
        if (com.fersaiyan.cyanbridge.ai.live.GeminiLiveForegroundService.sessionRunning) return true
        return runCatching {
            val settings = com.fersaiyan.cyanbridge.ai.vision.ImageQuestionPreferences.get(app)
            com.fersaiyan.cyanbridge.ai.live.GeminiLivePermissionGateActivity.launch(
                context = app,
                language = settings.appLanguageTag.ifBlank { "ko" },
                imagePrompt = com.fersaiyan.cyanbridge.ai.vision.ImageQuestionPromptResolver.baseQuestion(settings, null),
                useRelay = false,
            )
            Log.i(TAG, "wake -> Gemini Live as 구름이")
            true
        }.getOrElse { Log.w(TAG, "live start failed: ${it.javaClass.simpleName}"); false }
    }

    /** One microphone window; "헤이 구름" is caught from partial results too, so she answers the moment it is heard. */
    private suspend fun listenOnce(app: Context): Heard = suspendCancellableCoroutine { cont ->
        val rec = ensureRecognizer(app)
        if (rec == null) {
            if (cont.isActive) cont.resume(Heard(Kind.ERROR, code = -1))
            return@suspendCancellableCoroutine
        }
        var done = false
        val timeout = scope.launch {
            delay(LISTEN_TIMEOUT_MS)
            if (!done) {
                done = true
                runCatching { rec.cancel() }
                if (cont.isActive) cont.resume(Heard(Kind.SILENCE))
            }
        }
        fun finish(h: Heard) {
            if (done) return
            done = true
            timeout.cancel()
            if (cont.isActive) cont.resume(h)
        }
        fun check(texts: List<String>?) {
            val first = texts?.firstOrNull()?.trim().orEmpty()
            if (first.isEmpty()) return
            if (GrumEyeScript.isWakeWord(first)) {
                runCatching { rec.cancel() }
                finish(Heard(Kind.TEXT, first))
            }
        }
        runCatching {
            rec.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    check(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                }

                override fun onResults(results: Bundle?) {
                    val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val first = texts?.firstOrNull().orEmpty()
                    finish(Heard(Kind.TEXT, first))
                }

                override fun onError(error: Int) {
                    // A cancel from yieldToEye (the eye took over) is not the phone refusing: it is just silence.
                    if (GrumEye.isTalking()) {
                        finish(Heard(Kind.SILENCE))
                        return
                    }
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> finish(Heard(Kind.SILENCE))
                        else -> finish(Heard(Kind.ERROR, code = error))
                    }
                }
            })
            rec.startListening(intent())
        }.onFailure {
            Log.w(TAG, "listen failed: ${it.javaClass.simpleName}")
            finish(Heard(Kind.ERROR, code = -2))
        }
        cont.invokeOnCancellation {
            timeout.cancel()
            runCatching { rec.cancel() }
        }
    }
}
