package com.fersaiyan.cyanbridge.grum

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.Toast
import com.fersaiyan.cyanbridge.ai.image.ImageThumbnailQuality
import com.fersaiyan.cyanbridge.ai.live.GeminiLiveForegroundService
import com.fersaiyan.cyanbridge.ai.live.GrumLive
import com.fersaiyan.cyanbridge.ai.questions.AssistantSpeaker
import com.fersaiyan.cyanbridge.devices.DeviceProfileStore
import com.fersaiyan.cyanbridge.glasses.GlassesAiPhotoCapture
import com.fersaiyan.cyanbridge.glasses.HeyCyanPhotoReadyTimeoutException
import com.fersaiyan.cyanbridge.localmodels.remote.RemoteOpenAiClient
import com.fersaiyan.cyanbridge.localmodels.remote.RemoteOpenAiPrefs
import com.fersaiyan.cyanbridge.shared.ai.GrumAiChoice
import com.fersaiyan.cyanbridge.shared.ai.OpenAiCompatible
import com.fersaiyan.cyanbridge.shared.devices.DeviceClass
import com.fersaiyan.cyanbridge.shared.eye.GrumEyeScript
import com.oudmon.ble.base.bluetooth.BleOperateManager
import com.oudmon.ble.base.communication.LargeDataHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * 구름이 눈 — the glasses camera as 구름이's eye (owner 2026-12-18: "완전 우리식대로 … 구름이 눈을 만드는거야").
 *
 * 1.0.8 — "계속 보면서 대화해야 하고 문제도 풀고 분석하고, 답변은 빨라야 하고":
 * - **look()**: one frame → 구름이 answers (vision rule: read the writing, name the thing, never guess).
 * - **solve()**: 문제 풀이 — reads the text/formula/choices and answers 공식 → 풀이 → 정답.
 * - **startConversation()**: continuous talk. After each answer she listens for the follow-up; "다시 봐줘 / 지금 이건
 *   뭐야" / "이거 보여?" / the 지금 보기 button takes a **fresh frame** (1.0.11: only then — "헤이 구름" alone is a voice-only
 *   talk), and the last lines of this talk travel with every request (`history`). "그만" or two silent turns end it.
 * - **remember()**: the same frame, kept in her notes (`add_note`, folder "구름이 눈"; phone fallback).
 * - **setQuiet()**: 조용한 동행 — Live stops, only the wake word / button wakes her.
 * - **quickMemo()**: a vocal / melody idea saved at once (notes folder "보컬·악상 메모" + phone copy).
 * - **askText()**: the same free window without a photo (chat tab).
 *
 * Speed: the answer comes through the server's streaming twin (`/glasses/live/grum-turn/stream`): the first sentence
 * is spoken as soon as it exists, each audio piece played in order. The photo is shrunk to [MAX_EDGE] px / JPEG
 * [JPEG_QUALITY] — text stays readable, the upload is a fraction of the raw frame. If the stream cannot answer, the
 * plain grum-turn and then the OpenAI-compatible route (`/chat/completions`) are tried.
 *
 * 1.0.27 (owner 2026-12-19: "위치정보 권한줘서 날씨나 일상 소통 대화 쉽고 빠르게 … 지금 속도가 많이 느려"):
 * - **Two photo sizes**: a daily look is shrunk to [MAX_EDGE_FAST] px / JPEG [JPEG_QUALITY_FAST] (faster upload and
 *   AI reading); a problem ([MAX_EDGE] px / [JPEG_QUALITY]) keeps the sharp detail small print needs.
 * - **Richer request body**: `mode` (look/solve/chat/remember), `fast: true`, and `loc: {lat, lon}` from
 *   [GrumLocation] — the server can take its fast free road and answer weather from the phone's own position.
 * - **Warm connection**: [warmup] does one light GET (`/models`) on a background thread so the TCP/TLS
 *   handshake is already done when the owner asks. solve uses a 45 s read timeout ([httpSolve]) and its
 *   whole 공식 → 풀이 → 정답 stays on screen, spoken as the core answer line.
 * - **Latest open-source glass habits**: audio focus is a transient *duck* (music lowers, never stays paused),
 *   A2DP stays the output while the phone mic is the input (no needless SCO), and a glasses request yields any
 *   waiting wake-listener/speech at once.
 *
 * Nothing here invents a route: the key and address are the ones the owner already saved for the 구름 server.
 */
object GrumEye {
    private const val TAG = "GrumEye"
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    private const val PREFS = "grum_eye"
    private const val KEY_QUIET = "quiet"
    private const val KEY_LAST_ANSWER = "last_answer"
    private const val KEY_LAST_SAVED = "last_saved"
    private const val MAX_IMAGE_BYTES = 3 * 1024 * 1024
    private const val LOCAL_MEMORY_FILE = "grum_eye_memory.jsonl"
    /** solve: small print and formulas stay readable. */
    private const val MAX_EDGE = 1280
    private const val JPEG_QUALITY = 82
    /** 1.0.27 look: a lighter frame uploads and reads faster; fine for "what is this". */
    private const val MAX_EDGE_FAST = 768
    private const val JPEG_QUALITY_FAST = 72
    private const val SOLVE_READ_TIMEOUT_S = 45L
    private const val WARMUP_MIN_INTERVAL_MS = 60_000L
    private const val HISTORY_MAX = 6
    private const val LISTEN_TIMEOUT_MS = 12_000L
    private const val SILENT_TURNS_TO_END = 2

    /** What the 구름이 눈 section shows. Everything but [quiet] is about the last look / the talk going on now. */
    data class EyeState(
        val busy: Boolean = false,
        /** What is happening right now ("안경으로 사진 찍는 중…"), empty when idle. */
        val stage: String = "",
        val answer: String? = null,
        val savedTitle: String? = null,
        val error: String? = null,
        val quiet: Boolean = false,
        /** Continuous talk is on: after answering, 구름이 listens for the next question. */
        val conversation: Boolean = false,
        /** The microphone is open for the follow-up right now. */
        val listening: Boolean = false,
        /** The last follow-up that was heard in the continuous talk. */
        val heard: String = "",
        /** "", "look", "solve", "remember" — the answer on screen belongs to this action. */
        val mode: String = "",
        /** How many exchanges this continuous talk has had. */
        val turns: Int = 0,
        /** Whether the last answer can be kept as a wrong-answer note (solve mode). */
        val canSaveWrong: Boolean = false,
        /** The photo the glasses just took (what 구름이 is looking at), for the live screen. */
        val photo: ByteArray? = null,
    ) {
        /** The shared home screen's own type, filled by name (the two are the same shape). */
        fun toUi(): com.fersaiyan.cyanbridge.shared.ui.grum.GrumEyeUi =
            com.fersaiyan.cyanbridge.shared.ui.grum.GrumEyeUi(
                busy = busy,
                stage = stage,
                answer = answer,
                savedTitle = savedTitle,
                error = error,
                quiet = quiet,
                conversation = conversation,
                listening = listening,
                heard = heard,
                mode = mode,
                turns = turns,
                canSaveWrong = canSaveWrong,
                photo = photo,
            )
    }

    private data class Line(val fromUser: Boolean, val text: String)

    private enum class HeardKind { TEXT, SILENCE, ERROR }
    private data class Heard(val kind: HeardKind, val text: String = "", val code: Int = 0)

    private val _state = MutableStateFlow(EyeState())
    val state: StateFlow<EyeState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    @Volatile
    private var conversationActive = false

    @Volatile
    private var voicePlayer: MediaPlayer? = null

    @Volatile
    private var recognizer: SpeechRecognizer? = null

    /** Lets a button end the current microphone wait with a made-up line (see [lookNow]). */
    @Volatile
    private var wakeListen: ((Heard) -> Unit)? = null
    private var earlyShot: kotlinx.coroutines.Deferred<ByteArray>? = null
    private lateinit var appContext: Context

    /** Asked to stop (button) while a turn is in flight. */
    @Volatile
    private var stopRequested = false

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** solve answers are longer: the same pool and handshakes, a longer wait between stream reads. */
    private val httpSolve: OkHttpClient by lazy {
        http.newBuilder().readTimeout(SOLVE_READ_TIMEOUT_S, TimeUnit.SECONDS).build()
    }

    /** True while the eye owns the glasses and the microphone (one look or a whole talk); the wake listener waits. */
    fun isTalking(): Boolean = conversationActive || job?.isActive == true

    @Volatile
    private var lastWarmupMs = 0L

    /**
     * 1.0.27: takes the TCP/TLS handshake off the first question's path — one light GET (`/models`, the same check
     * as "연결 테스트") in the background at app start and when the glasses link comes up. Also primes the location
     * cache so the first turn already carries `loc`. Silent on failure; runs at most once a minute.
     */
    fun warmup(context: Context) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        if (now - lastWarmupMs < WARMUP_MIN_INTERVAL_MS) return
        val ep = endpoint(app) ?: return
        lastWarmupMs = now
        scope.launch(Dispatchers.IO) {
            runCatching { GrumLocation.cached(app) }
            val t0 = System.currentTimeMillis()
            runCatching {
                val request = Request.Builder()
                    .url(ep.first + "/models")
                    .header("Authorization", "Bearer ${ep.second}")
                    .get()
                    .build()
                http.newCall(request).execute().use { res ->
                    Log.i(TAG, "warmup HTTP ${res.code} in ${System.currentTimeMillis() - t0}ms")
                }
            }.onFailure { Log.w(TAG, "warmup failed: ${it.javaClass.simpleName}") }
        }
    }

    /**
     * 1.0.27 (CyanBridge v2.6.1 — glasses question first): a new eye request yields whatever was waiting for
     * the microphone or still speaking, so nothing stands between the owner's question and its answer.
     */
    private fun yieldToEye(app: Context) {
        runCatching { GrumWake.yieldToEye() }
        val old = voicePlayer
        voicePlayer = null
        runCatching { old?.stop() }
        runCatching { old?.release() }
        speechGeneration += 1
        runCatching { eyeSpeaker?.stopSpeaking() }
        releaseAllDuckFocus(app)
        keepA2dpForMic(app)
    }

    /** Reads the saved quiet mode and the last look back (the screen was closed and reopened). */
    fun refresh(context: Context) {
        val prefs = prefs(context)
        if (job?.isActive == true) return
        _state.value = _state.value.copy(
            quiet = prefs.getBoolean(KEY_QUIET, false),
            answer = prefs.getString(KEY_LAST_ANSWER, null),
            savedTitle = prefs.getString(KEY_LAST_SAVED, null),
        )
    }

    fun isQuiet(context: Context): Boolean = prefs(context).getBoolean(KEY_QUIET, false)

    /** 원터치 시야 질문: take one frame and ask 구름이 about it. [asked] is what the owner said, if anything. */
    fun look(context: Context, asked: String? = null) {
        beginOneShot(context, asked = asked, remember = false, problem = false)
    }

    /** 문제 풀이: the frame is a problem (text/formula/choices) — 공식 → 풀이 → 정답. */
    fun solve(context: Context, asked: String? = null) {
        beginOneShot(context, asked = asked, remember = false, problem = true)
    }

    /** 본 것 기억하기: take one frame, have 구름이 put it in a line, and keep that line in her notes. */
    fun remember(context: Context) {
        beginOneShot(context, asked = null, remember = true, problem = false)
    }

    /** 연속 대화 시작: look once, answer, then keep listening for follow-ups ("계속 보면서 대화"). */
    fun startConversation(context: Context, problem: Boolean = false, look: Boolean = true) {
        val app = context.applicationContext
        appContext = app
        if (job?.isActive == true) {
            Toast.makeText(app, "아직 구름이가 보고 있어요", Toast.LENGTH_SHORT).show()
            return
        }
        val blocked = blockedReason(app)
        if (blocked != null) {
            _state.value = _state.value.copy(busy = false, stage = "", error = blocked)
            Toast.makeText(app, blocked, Toast.LENGTH_LONG).show()
            return
        }
        if (!hasMicPermission(app)) {
            val msg = "마이크 권한이 없어서 이어서 듣지 못해요. 한 번만 보고 싶으면 '지금 눈으로 보기'를 눌러 주세요."
            _state.value = _state.value.copy(busy = false, stage = "", error = msg)
            Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
            return
        }
        // The voice engine takes the audio focus while she speaks and music apps stay paused afterwards: remember, and press play at the end.
        val musicWasOn = runCatching {
            (app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager).isMusicActive
        }.getOrDefault(false)
        yieldToEye(app)
        conversationActive = true
        stopRequested = false
        _state.value = _state.value.copy(
            busy = true,
            stage = if (look) "안경으로 사진 찍는 중…" else "듣고 있어요… 말해 주세요",
            error = null,
            answer = null,
            conversation = true,
            listening = false,
            heard = "",
            mode = if (problem) "solve" else "look",
            turns = 0,
            canSaveWrong = false,
        )
        job = scope.launch {
            try {
                runConversation(app, problem, look)
            } catch (e: Exception) {
                Log.w(TAG, "talk failed: ${e.javaClass.simpleName}")
                _state.value = _state.value.copy(
                    busy = false,
                    stage = "",
                    error = "구름이가 보지 못했어요. " + failureLine(e),
                )
            } finally {
                conversationActive = false
                earlyShot?.cancel(); earlyShot = null
                destroyRecognizer()
                if (musicWasOn) resumeMusic(app)
                _state.value = _state.value.copy(
                    busy = false,
                    conversation = false,
                    listening = false,
                    stage = "",
                )
            }
        }
    }

    private fun resumeMusic(app: Context) {
        runCatching {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            if (am.isMusicActive) return
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
            Log.i(TAG, "music resumed after the talk")
        }
    }

    /** "지금 보기" button: during a talk, ends the wait for speech so the next turn takes a fresh photo; otherwise starts a looking talk. */
    fun lookNow(context: Context) {
        if (!conversationActive) {
            startConversation(context, look = true)
            return
        }
        if (_state.value.busy) {
            Toast.makeText(context.applicationContext, "답하는 중이에요. 끝나면 눌러 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        cancelListening()
        wakeListen?.invoke(Heard(HeardKind.TEXT, "지금 이거 봐줘"))
    }

    /** Ends the continuous talk ("그만" button). The answer already on screen stays. */
    fun stopConversation(context: Context) {
        stopRequested = true
        conversationActive = false
        cancelListening()
        // Stop what she is saying right now — the talk ends at once, together with her voice.
        val old = voicePlayer
        voicePlayer = null
        runCatching { old?.stop() }
        runCatching { old?.release() }
        speechGeneration += 1
        runCatching { eyeSpeaker?.stopSpeaking() }
        releaseAllDuckFocus(context.applicationContext)
        scope.launch {
            _state.value = _state.value.copy(listening = false, stage = "그만 들을게요.")
        }
    }

    /**
     * 조용한 동행: on = Live stops and only the glasses' own wake word/button wakes her; off = as before.
     * The wake word lives in the glasses' firmware; the app only keeps its detector switched on.
     */
    fun setQuiet(context: Context, on: Boolean) {
        val app = context.applicationContext
        prefs(app).edit().putBoolean(KEY_QUIET, on).apply()
        _state.value = _state.value.copy(
            quiet = on,
            error = null,
            stage = if (on) "조용히 듣고 있어요. 부르면 눈 떠요." else "",
        )
        if (on) {
            runCatching { GeminiLiveForegroundService.stop(app) }
                .onFailure { Log.w(TAG, "Live stop failed: ${it.javaClass.simpleName}") }
            enableGlassesWake(app)
        }
        Toast.makeText(app, if (on) "조용한 동행 — 부를 때만 보고 대답해요" else "조용한 동행 꺼짐", Toast.LENGTH_SHORT).show()
    }

    // ---- one-shot look -----------------------------------------------------------------------------------------

    private fun beginOneShot(context: Context, asked: String?, remember: Boolean, problem: Boolean) {
        val app = context.applicationContext
        if (job?.isActive == true) {
            Toast.makeText(app, "아직 구름이가 보고 있어요", Toast.LENGTH_SHORT).show()
            return
        }
        val blocked = blockedReason(app)
        if (blocked != null) {
            _state.value = _state.value.copy(busy = false, stage = "", error = blocked)
            Toast.makeText(app, blocked, Toast.LENGTH_LONG).show()
            return
        }
        yieldToEye(app)
        _state.value = _state.value.copy(
            busy = true,
            stage = "안경으로 사진 찍는 중…",
            error = null,
            conversation = false,
            listening = false,
            heard = "",
            mode = if (remember) "remember" else if (problem) "solve" else "look",
            canSaveWrong = false,
        )
        job = scope.launch {
            try {
                runLook(app, asked = asked, remember = remember, problem = problem)
            } catch (e: Exception) {
                Log.w(TAG, "look failed: ${e.javaClass.simpleName}")
                _state.value = _state.value.copy(
                    busy = false,
                    stage = "",
                    error = "구름이가 보지 못했어요. " + failureLine(e),
                )
            }
        }
    }

    private suspend fun runLook(context: Context, asked: String?, remember: Boolean, problem: Boolean) {
        val question = when {
            remember -> GrumEyeScript.REMEMBER_QUESTION
            problem -> GrumEyeScript.problem(asked)
            else -> GrumEyeScript.question(asked)
        }
        val jpeg = capture(context, sharp = problem)
        stage("구름이가 보고 있어요…")

        if (remember) {
            val reply = askOnce(context, question, jpeg, history = emptyList(), mode = "remember", stream = false)
            val clean = reply.reply.trim()
            if (clean.isEmpty()) throw IllegalStateException("빈 답이 왔어요")
            val title = GrumEyeScript.memoryTitle(stampNow())
            val body = GrumEyeScript.memoryBody(clean)
            stage("기억에 남기는 중…")
            val kept = saveNote(context, title, body, GrumEyeScript.MEMORY_FOLDER)
            if (!kept) keepOnPhone(context, LOCAL_MEMORY_FILE, title, body)
            val savedLabel = if (kept) title else "$title (폰에 남김)"
            _state.value = _state.value.copy(savedTitle = savedLabel, busy = false, stage = "", error = null)
            prefs(context).edit().putString(KEY_LAST_SAVED, savedLabel).apply()
            GrumChat.append(context, fromUser = false, text = clean, tag = "기억")
            speakWithTts(context, GrumEyeScript.savedCue(clean))
            return
        }

        // Look / solve: streaming first so the answer starts speaking as soon as the first sentence exists.
        val history = ArrayList<Line>()
        val mode = if (problem) "solve" else "look"
        val reply = askStreamingOrFallback(context, question, jpeg, history, mode) { partial ->
            _state.value = _state.value.copy(answer = partial)
        }
        val cleanReply = reply.trim()
        if (cleanReply.isEmpty()) throw IllegalStateException("빈 답이 왔어요")
        _state.value = _state.value.copy(
            answer = cleanReply,
            busy = false,
            stage = "",
            error = null,
            canSaveWrong = problem,
        )
        prefs(context).edit().putString(KEY_LAST_ANSWER, cleanReply).apply()
        GrumChat.append(context, fromUser = false, text = cleanReply, tag = if (problem) "문제" else "눈")
        runCatching { GrumLive.log(context, asked?.trim().orEmpty().ifEmpty { if (problem) "이 문제 풀어줘" else "지금 뭐 보여?" }, cleanReply) }
    }

    // ---- continuous talk ---------------------------------------------------------------------------------------

    private suspend fun runConversation(context: Context, startWithProblem: Boolean, startWithLook: Boolean) {
        val history = ArrayList<Line>()
        var problemMode = startWithProblem
        var jpeg: ByteArray? = null
        var turns = 0
        // Voice only until a look is asked for: the first look comes with the button, later ones with "이거 보여?" etc.
        var needFrame = startWithLook
        var pendingQuestion: String? = when {
            !startWithLook -> null
            problemMode -> GrumEyeScript.problem(null)
            else -> GrumEyeScript.question(null)
        }
        var pendingSpoken: String = if (problemMode) "사진 속 문제를 풀어 줘" else "지금 눈으로 보기"

        while (conversationActive && !stopRequested) {
            val question = pendingQuestion
            if (question != null) {
                // 1) a fresh frame only when a look was asked for; if the shot fails the last good frame carries on.
                if (needFrame) {
                    stage("안경으로 사진 찍는 중…")
                    try {
                        val early = earlyShot
                        earlyShot = null
                        jpeg = early?.await() ?: capture(context, sharp = problemMode)
                    } catch (e: Exception) {
                        if (jpeg == null) throw e
                        Log.w(TAG, "capture failed, going on without a new frame: ${e.message}")
                        _state.value = _state.value.copy(stage = "새 사진을 못 받았어요. 방금 본 화면으로 이어가요…")
                    }
                    needFrame = false
                }

                // 2) ask 구름이 (streaming; the first sentence is spoken the moment it exists)
                _state.value = _state.value.copy(
                    busy = true,
                    stage = if (turns == 0) "구름이가 보고 있어요…" else "구름이가 답하는 중…",
                    error = null,
                    listening = false,
                )
                val t0 = System.currentTimeMillis()
                val spokenByUser = pendingSpoken
                var firstAt = 0L
                // 1.0.27: chat = voice only (no frame), solve = problem, look = a photo of a scene.
                val turnMode = when {
                    problemMode -> "solve"
                    jpeg == null -> "chat"
                    else -> "look"
                }
                val reply = askStreamingOrFallback(context, question, jpeg, history, turnMode) { partial ->
                    if (firstAt == 0L) { firstAt = System.currentTimeMillis(); Log.i(TAG, "first words after ${firstAt - t0}ms (photo=${jpeg?.size ?: 0}B mode=$turnMode)") }
                    _state.value = _state.value.copy(answer = partial)
                }.trim()
                if (reply.isEmpty()) throw IllegalStateException("서버가 답을 주지 않았어요")
                turns += 1
                if (spokenByUser.isNotBlank()) history.add(Line(true, spokenByUser))
                history.add(Line(false, reply))
                while (history.size > HISTORY_MAX) history.removeAt(0)
                GrumChat.append(context, fromUser = true, text = spokenByUser.ifBlank { question }, tag = "안경")
                GrumChat.append(context, fromUser = false, text = reply, tag = if (problemMode) "문제" else "눈")
                runCatching { GrumLive.log(context, spokenByUser.ifBlank { question }, reply) }
                _state.value = _state.value.copy(
                    answer = reply,
                    turns = turns,
                    busy = false,
                    stage = "",
                    canSaveWrong = problemMode,
                )
                prefs(context).edit().putString(KEY_LAST_ANSWER, reply).apply()
                Log.i(TAG, "talk turn $turns in ${System.currentTimeMillis() - t0}ms")
                if (!conversationActive || stopRequested) break
            }

            // 3) listen for the next thing until something is heard or she has been quiet long enough
            var heardText: String? = null
            var silent = 0
            while (conversationActive && !stopRequested && heardText == null) {
                _state.value = _state.value.copy(listening = true, stage = "듣고 있어요… 말해 주세요")
                val h = listenOnce(context)
                _state.value = _state.value.copy(listening = false)
                if (!conversationActive || stopRequested) break
                when (h.kind) {
                    HeardKind.SILENCE -> {
                        silent += 1
                        if (silent >= SILENT_TURNS_TO_END) {
                            _state.value = _state.value.copy(stage = "조용해서 그만 들을게요.")
                            conversationActive = false
                        } else {
                            _state.value = _state.value.copy(stage = "아직 듣고 있어요…")
                        }
                    }
                    HeardKind.ERROR -> {
                        Log.w(TAG, "listen error ${h.code}")
                        _state.value = _state.value.copy(error = "마이크를 쓰지 못했어요 (${h.code})", stage = "")
                        conversationActive = false
                    }
                    HeardKind.TEXT -> {
                        val text = h.text.trim()
                        if (text.isEmpty()) { silent += 1; continue }
                        _state.value = _state.value.copy(heard = text)
                        if (GrumEyeScript.endsTalk(text)) {
                            _state.value = _state.value.copy(stage = "그만 볼게요.")
                            conversationActive = false
                        } else {
                            heardText = text
                        }
                    }
                }
            }
            val text = heardText
            if (!conversationActive || stopRequested || text == null) break

            // 4) a look was asked for ("이거 보여?", "다시 봐줘", "이 문제 풀어줘") → fresh frame; otherwise just talk
            val look = GrumEyeScript.wantsLook(text) || GrumEyeScript.wantsLookAgain(text)
            if (!look) { earlyShot?.cancel(); earlyShot = null }
            if (look) {
                needFrame = true
                problemMode = problemMode || GrumEyeScript.wantsSolve(text)
                pendingQuestion = if (problemMode) GrumEyeScript.problem(text) else GrumEyeScript.question(text)
            } else {
                pendingQuestion = if (jpeg == null) GrumEyeScript.chat(text) else GrumEyeScript.followUp(text)
            }
            pendingSpoken = text
        }
        if (turns > 0) _state.value = _state.value.copy(stage = _state.value.stage.ifBlank { "대화를 마쳤어요." })
    }

    // ---- microphone (continuous talk + wake word both use SpeechRecognizer, one at a time) --------------------

    private fun hasMicPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun ensureRecognizer(context: Context): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        recognizer?.let { return it }
        return runCatching { SpeechRecognizer.createSpeechRecognizer(context) }
            .onFailure { Log.w(TAG, "recognizer create failed: ${it.javaClass.simpleName}") }
            .getOrNull()
            ?.also { recognizer = it }
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun cancelListening() {
        runCatching { recognizer?.cancel() }
    }

    private fun listenIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
    }

    /** One microphone window; resumes with what was heard, a silence, or an error. Runs on the main thread. */
    private suspend fun listenOnce(context: Context): Heard = suspendCancellableCoroutine { cont ->
        val rec = ensureRecognizer(context)
        if (rec == null) {
            if (cont.isActive) cont.resume(Heard(HeardKind.ERROR, code = -1))
            return@suspendCancellableCoroutine
        }
        var done = false
        val timeout = scope.launch {
            delay(LISTEN_TIMEOUT_MS)
            if (!done) {
                done = true
                cancelListening()
                if (cont.isActive) cont.resume(Heard(HeardKind.SILENCE))
            }
        }
        fun finish(h: Heard) {
            if (done) return
            done = true
            timeout.cancel()
            wakeListen = null
            if (cont.isActive) cont.resume(h)
        }
        wakeListen = ::finish
        runCatching {
            rec.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {
                    // "이거 보여?" is heard before the sentence ends: the photo is taken while she is still finishing it.
                    val part = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (earlyShot == null && conversationActive && part.isNotBlank() &&
                        (GrumEyeScript.wantsLook(part) || GrumEyeScript.wantsLookAgain(part))
                    ) {
                        val sharp = GrumEyeScript.wantsSolve(part)
                        earlyShot = scope.async { capture(appContext, sharp) }
                        Log.i(TAG, "photo started while still listening")
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onError(error: Int) {
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> finish(Heard(HeardKind.SILENCE))
                        else -> finish(Heard(HeardKind.ERROR, code = error))
                    }
                }

                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    finish(Heard(HeardKind.TEXT, text = text))
                }
            })
            rec.startListening(listenIntent())
        }.onFailure {
            Log.w(TAG, "listen failed: ${it.javaClass.simpleName}")
            finish(Heard(HeardKind.ERROR, code = -2))
        }
        cont.invokeOnCancellation {
            timeout.cancel()
            cancelListening()
        }
    }

    // ---- the server -----------------------------------------------------------------------------------------

    private data class Answer(val reply: String, val audioBase64: String?, val mime: String?)

    private fun endpoint(context: Context): Pair<String, String>? {
        if (!runCatching { RemoteOpenAiPrefs.isActive(context) }.getOrDefault(false)) return null
        val base = OpenAiCompatible.serverBaseUrl(RemoteOpenAiPrefs.getBaseUrl(context))
        val key = runCatching { RemoteOpenAiPrefs.getApiKey(context) }.getOrDefault("").trim()
        if (base.isEmpty() || key.isEmpty() || !base.startsWith("https://")) return null
        return base to key
    }

    private fun historyJson(history: List<Line>): JSONArray {
        val arr = JSONArray()
        history.takeLast(HISTORY_MAX).forEach { line ->
            arr.put(JSONObject().put("role", if (line.fromUser) "user" else "grum").put("text", line.text.take(160)))
        }
        return arr
    }

    /**
     * 1.0.27: the body carries `mode` ("look" | "solve" | "chat" | "remember") and `fast: true` so the
     * server can answer on its fast free road, plus `loc: {lat, lon}` from the phone's own last fix when the
     * owner allowed location — weather questions then need no extra round trip.
     */
    private fun requestBody(
        context: Context,
        question: String,
        jpeg: ByteArray?,
        history: List<Line>,
        mode: String,
    ): JSONObject {
        val body = JSONObject().put("text", question)
        if (jpeg != null) {
            body.put("imageBase64", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg))
            body.put("mimeType", "image/jpeg")
        }
        if (history.isNotEmpty()) body.put("history", historyJson(history))
        body.put("mode", mode)
        body.put("fast", true)
        GrumLocation.cached(context.applicationContext)?.let { fix ->
            body.put("loc", JSONObject().put("lat", fix.lat).put("lon", fix.lon))
        }
        return body
    }

    /** What is read aloud for an answer: for a problem, the core answer line; otherwise the usual short speech. */
    private fun speechFor(mode: String, reply: String): String =
        if (mode == "solve") GrumEyeScript.forSolveSpeech(reply) else GrumEyeScript.forSpeech(reply)

    /** Logs a server-measured `ms` value ("turn ms=…") when a response or `done` event carries one. */
    private fun logServerMs(where: String, json: JSONObject) {
        if (!json.has("ms")) return
        Log.i(TAG, "turn ms=${json.opt("ms")} ($where)")
    }

    /**
     * Streaming first (first sentence spoken the moment it exists), then the plain grum-turn, then the
     * OpenAI-compatible route. [onPartial] receives the answer text as it grows. Audio chunks are played in order.
     */
    private suspend fun askStreamingOrFallback(
        context: Context,
        question: String,
        jpeg: ByteArray?,
        history: List<Line>,
        mode: String,
        speakAudio: Boolean = true,
        onPartial: (String) -> Unit,
    ): String {
        var streamSpoke = false
        val streamed = runCatching {
            askGrumTurnStream(context, question, jpeg, history, mode, speakAudio, onPartial) { streamSpoke = true }
        }.onFailure { Log.w(TAG, "stream failed: ${it.javaClass.simpleName}") }.getOrNull()
        if (!streamed.isNullOrBlank()) {
            // A text-only stream (no audio pieces) is still read aloud; for a problem, the core answer line.
            if (speakAudio && !streamSpoke) speakWithTts(context, speechFor(mode, streamed))
            return streamed
        }

        val plain = runCatching { askGrumTurn(context, question, jpeg, history, mode) }.getOrNull()
        if (plain != null && plain.reply.isNotBlank()) {
            onPartial(plain.reply)
            if (speakAudio && !speakAnswer(context, plain)) speakWithTts(context, speechFor(mode, plain.reply))
            return plain.reply
        }
        val chat = askChatCompletions(context, question, jpeg, history)
            ?: throw IllegalStateException("서버가 답을 주지 않았어요")
        onPartial(chat)
        if (speakAudio) speakWithTts(context, speechFor(mode, chat))
        return chat
    }

    private suspend fun askOnce(
        context: Context,
        question: String,
        jpeg: ByteArray,
        history: List<Line>,
        mode: String,
        stream: Boolean,
    ): Answer {
        if (stream) {
            var acc = ""
            val s = runCatching { askGrumTurnStream(context, question, jpeg, history, mode, true, onPartial = { p -> acc = p }) }.getOrNull()
            if (!s.isNullOrBlank()) return Answer(s, null, null)
        }
        return askGrumTurn(context, question, jpeg, history, mode)
            ?: askChatCompletions(context, question, jpeg, history)?.let { Answer(it, null, null) }
            ?: throw IllegalStateException("서버가 답을 주지 않았어요")
    }

    /**
     * The server's streaming twin `POST /glasses/live/grum-turn/stream` (SSE `data: {...}`):
     * `{say, audioBase64, mime}` pieces as they are made, then `{done:true, reply, ...}`.
     * Each audio piece is played before the next is read (order kept, no overlap). Returns null when nothing came.
     * solve waits up to [SOLVE_READ_TIMEOUT_S] seconds between reads ([httpSolve]); [onAudioPlayed] tells the
     * caller that a voice piece actually played (so a text-only answer still gets read aloud).
     */
    private suspend fun askGrumTurnStream(
        context: Context,
        question: String,
        jpeg: ByteArray?,
        history: List<Line>,
        mode: String,
        speakAudio: Boolean = true,
        onPartial: (String) -> Unit,
        onAudioPlayed: () -> Unit = {},
    ): String? = withContext(Dispatchers.IO) {
        val (base, key) = endpoint(context) ?: return@withContext null
        val body = requestBody(context, question, jpeg, history, mode).toString()
        val request = Request.Builder()
            .url(base + "/glasses/live/grum-turn/stream")
            .header("Authorization", "Bearer $key")
            .header("Accept", "text/event-stream")
            .post(body.toRequestBody(JSON_TYPE))
            .build()
        val client = if (mode == "solve") httpSolve else http
        var acc = ""
        var finalReply: String? = null
        var gotAny = false
        var ducked = false
        try {
            if (speakAudio) {
                duckFocusForVoice(context.applicationContext)
                ducked = true
            }
            client.newCall(request).execute().use { res ->
                if (!res.isSuccessful) {
                    Log.w(TAG, "stream HTTP ${res.code}")
                    return@withContext null
                }
                val source = res.body?.source() ?: return@withContext null
                while (true) {
                    if (stopRequested) break
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val json = runCatching { JSONObject(line.substring(5).trim()) }.getOrNull() ?: continue
                    logServerMs("stream", json)
                    if (json.optBoolean("done")) {
                        val r = json.optString("reply").takeIf { it.isNotBlank() }
                        if (r != null) finalReply = r
                        if (json.has("ok") && !json.optBoolean("ok", true) && acc.isBlank()) break
                        break
                    }
                    val say = json.optString("say")
                    val audio = json.optString("audioBase64")
                    if (say.isNotBlank()) {
                        acc = if (acc.isBlank()) say else "$acc $say"
                        gotAny = true
                        withContext(Dispatchers.Main.immediate) { onPartial(acc) }
                    }
                    if (audio.isNotBlank()) {
                        gotAny = true
                        if (speakAudio && playVoiceBlocking(context, audio)) onAudioPlayed()
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "stream read failed: ${e.javaClass.simpleName}")
        } finally {
            if (ducked) releaseDuckFocus(context.applicationContext)
        }
        val out = finalReply ?: acc.takeIf { it.isNotBlank() }
        if (out != null && gotAny) withContext(Dispatchers.Main.immediate) { onPartial(out) }
        out
    }

    /** One frame + the words → 구름이's answer and her own voice (free, no Gemini quota). */
    private suspend fun askGrumTurn(
        context: Context,
        question: String,
        jpeg: ByteArray?,
        history: List<Line>,
        mode: String,
    ): Answer? =
        withContext(Dispatchers.IO) {
            val (base, key) = endpoint(context) ?: return@withContext null
            val body = requestBody(context, question, jpeg, history, mode)
            val request = Request.Builder()
                .url(base + "/glasses/live/grum-turn")
                .header("Authorization", "Bearer $key")
                .post(body.toString().toRequestBody(JSON_TYPE))
                .build()
            val client = if (mode == "solve") httpSolve else http
            try {
                client.newCall(request).execute().use { res ->
                    val text = res.body?.string().orEmpty()
                    val json = runCatching { JSONObject(text) }.getOrNull()
                    if (json != null) logServerMs("grum-turn", json)
                    val reply = json?.optString("reply").orEmpty()
                    if (!res.isSuccessful || json?.optBoolean("ok") != true || reply.isBlank()) {
                        Log.w(TAG, "grum-turn HTTP ${res.code}")
                        return@withContext null
                    }
                    Answer(
                        reply = reply,
                        audioBase64 = json.optString("audioBase64").takeIf { it.isNotBlank() },
                        mime = json.optString("mime").takeIf { it.isNotBlank() },
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "grum-turn failed: ${e.javaClass.simpleName}")
                null
            }
        }

    /** The plain OpenAI-compatible route (the same key), when the one-turn window does not answer. */
    private suspend fun askChatCompletions(context: Context, question: String, jpeg: ByteArray?, history: List<Line>): String? =
        withContext(Dispatchers.IO) {
            val messages = ArrayList<Map<String, String>>()
            messages.add(
                mapOf(
                    "role" to "system",
                    "content" to "너는 구름이야. 안경으로 본 장면을 정확하게 보고, 글씨·수식·보기(①②③④)는 그대로 읽고 " +
                        "문제면 핵심 공식·풀이·정답을 짧게 말해 줘. 확실하지 않으면 추측하지 마.",
                ),
            )
            history.takeLast(HISTORY_MAX).forEach { line ->
                messages.add(mapOf("role" to if (line.fromUser) "user" else "assistant", "content" to line.text))
            }
            messages.add(mapOf("role" to "user", "content" to question))
            val paths = if (jpeg != null) {
                runCatching {
                    val file = eyeCacheDir(context).resolve("eye_question.jpg")
                    file.writeBytes(jpeg)
                    listOf(file.absolutePath)
                }.getOrDefault(emptyList())
            } else emptyList()
            runCatching {
                RemoteOpenAiClient.chatCompletion(
                    context = context,
                    messages = messages,
                    maxTokens = 220,
                    temperature = 0.3,
                    imagePaths = paths,
                )
            }.onFailure { Log.w(TAG, "chat completions failed: ${it.javaClass.simpleName}") }.getOrNull()
        }

    /** Writes one line into 구름이's notes through the glasses tool; false when the server did not take it. */
    private suspend fun saveNote(context: Context, title: String, body: String, folder: String): Boolean = withContext(Dispatchers.IO) {
        val args = JSONObject().put("title", title).put("body", body).put("folder", folder)
        val result = runCatching { GrumLive.runTool(context, "add_note", args) }.getOrNull()
            ?: return@withContext false
        val ok = result.optBoolean("ok", false) && result.optString("error").isEmpty()
        if (!ok) Log.w(TAG, "add_note refused: ${result.optString("error")}")
        ok
    }

    /** The note is never lost: one line per note in the app's own files. */
    private fun keepOnPhone(context: Context, fileName: String, title: String, body: String) {
        runCatching {
            val line = JSONObject()
                .put("at", System.currentTimeMillis())
                .put("title", title)
                .put("body", body)
                .toString()
            File(context.filesDir, fileName).appendText(line + "\n")
        }.onFailure { Log.w(TAG, "local write failed: ${it.javaClass.simpleName}") }
    }

    // ---- what the other tabs ask of the eye ----------------------------------------------------------------

    /** Text-only turn for the chat tab: same free window, same voice, recent lines as `history`. */
    suspend fun askText(context: Context, text: String, history: List<Pair<Boolean, String>>): String {
        val lines = history.map { Line(fromUser = it.first, text = it.second) }
        return askStreamingOrFallback(context, text, jpeg = null, history = lines, mode = "chat", speakAudio = false) { }
    }

    /** 단답카드 오답: keeps the problem and what 구름이 said in her notes (folder "단답카드 오답"), phone copy if off. */
    fun saveWrongNote(context: Context, answer: String, asked: String? = null) {
        val app = context.applicationContext
        val body = answer.trim()
        if (body.isEmpty()) return
        scope.launch {
            val title = GrumEyeScript.memoryTitle(stampNow()).replace("구름이 눈", "단답카드 오답")
            val full = if (asked.isNullOrBlank()) body else "문제: ${asked.trim()}\n풀이·정답: $body"
            val kept = runCatching { saveNote(app, title, full, GrumEyeScript.WRONG_FOLDER) }.getOrDefault(false)
            if (!kept) keepOnPhone(app, LOCAL_MEMORY_FILE, title, full)
            val label = if (kept) title else "$title (폰에 남김)"
            _state.value = _state.value.copy(savedTitle = label, canSaveWrong = false)
            prefs(app).edit().putString(KEY_LAST_SAVED, label).apply()
            Toast.makeText(app, "오답 메모에 남겼어요" + if (kept) "" else " (폰에)", Toast.LENGTH_SHORT).show()
        }
    }

    /** 빠른 보컬·악상 메모: saved locally at once, and into 구름이's notes (folder "보컬·악상 메모") when online. */
    fun quickMemo(context: Context, text: String, kind: String = "악상"): Boolean {
        val app = context.applicationContext
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val title = GrumEyeScript.memoTitle(kind, stampNow())
        keepOnPhone(app, GrumMemo.FILE, title, clean)
        GrumMemo.load(app)
        scope.launch {
            val kept = runCatching { saveNote(app, title, clean, GrumEyeScript.MEMO_FOLDER) }.getOrDefault(false)
            if (!kept) keepOnPhone(app, LOCAL_MEMORY_FILE, title, clean)
            Log.i(TAG, "quick memo saved online=$kept")
        }
        return true
    }

    // ---- voice ---------------------------------------------------------------------------------------------

    /** Plays 구름이's own recorded voice when the server sent one; false when there is none (then the phone speaks). */
    private suspend fun speakAnswer(context: Context, answer: Answer): Boolean {
        val audio = answer.audioBase64
        return !audio.isNullOrBlank() && playVoiceBlocking(context, audio)
    }

    /** Plays one mp3 piece and waits until it finishes (so streaming pieces never overlap). */
    private suspend fun playVoiceBlocking(context: Context, audioBase64: String): Boolean =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            runCatching {
                val file = eyeCacheDir(app).resolve("voice_${System.currentTimeMillis() % 100000}.mp3")
                file.writeBytes(Base64.getDecoder().decode(audioBase64))
                val player = MediaPlayer()
                val latch = CountDownLatch(1)
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                player.setDataSource(file.absolutePath)
                player.setOnCompletionListener { done ->
                    runCatching { done.release() }
                    latch.countDown()
                }
                player.setOnErrorListener { failed, _, _ ->
                    runCatching { failed.release() }
                    latch.countDown()
                    true
                }
                // 1.0.27: duck the music (never a hard pause) while her voice plays.
                duckFocusForVoice(app)
                voicePlayer = player
                player.prepare()
                player.start()
                var waited = 0L
                while (waited < 30_000L) {
                    if (latch.await(100, TimeUnit.MILLISECONDS)) break
                    // The talk was stopped while this piece was playing: drop it at once.
                    if (voicePlayer !== player || stopRequested) break
                    waited += 100
                }
                runCatching { player.release() }
                runCatching { file.delete() }
                if (voicePlayer === player) voicePlayer = null
                releaseDuckFocus(app)
                true
            }.onFailure { Log.w(TAG, "voice playback failed: ${it.javaClass.simpleName}"); releaseDuckFocus(app) }.getOrDefault(false)
        }

    @Volatile private var speechGeneration = 0L

    private fun speakWithTts(context: Context, text: String) {
        if (text.isBlank()) return
        val app = context.applicationContext
        val generation = ++speechGeneration
        scope.launch {
            duckFocusForVoice(app)
            val released = java.util.concurrent.atomic.AtomicBoolean(false)
            val done = {
                if (released.compareAndSet(false, true) && speechGeneration == generation) releaseDuckFocus(app)
            }
            runCatching { speaker(app).awaitStarted() }
                .onFailure { Log.w(TAG, "speech start failed: ${it.javaClass.simpleName}") }
            runCatching { speaker(app).speakVision(text) { done() } }
                .onFailure { Log.w(TAG, "speech failed: ${it.javaClass.simpleName}"); done() }
            // Safety: never hold the duck longer than the sentence could take (a missing TTS engine never calls back).
            launch {
                delay(4_000L + text.length * 180L)
                done()
            }
        }
    }

    // ---- 1.0.27: audio route & focus (VisionClaw PR #60, Intent-Lab) ---------------------------------------------

    @Volatile private var duckFocusRequest: AudioFocusRequest? = null
    @Volatile private var duckHolds = 0

    /**
     * A2DP stays the output (music and her voice keep going to the glasses) and the phone microphone is the
     * input. Nothing here enters SCO or communication mode; a stale communication mode left by another app is
     * cleared, because it pulls sound onto SCO and mutes the glasses for a moment.
     */
    private fun keepA2dpForMic(app: Context) {
        runCatching {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (am.mode == AudioManager.MODE_IN_COMMUNICATION && !am.isBluetoothScoOn) {
                am.mode = AudioManager.MODE_NORMAL
                Log.i(TAG, "audio route: stale communication mode cleared (A2DP out, phone mic in)")
            }
            Log.i(TAG, "audio route mode=${am.mode} sco=${am.isBluetoothScoOn} music=${am.isMusicActive}")
        }.onFailure { Log.w(TAG, "audio route check failed: ${it.javaClass.simpleName}") }
    }

    /**
     * AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK: music lowers for her voice instead of stopping and staying stopped.
     * Paired with [releaseDuckFocus]; nested pieces (a stream and its sentence) share one request.
     */
    @Synchronized
    private fun duckFocusForVoice(app: Context) {
        runCatching {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val request = duckFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .build()
                .also { duckFocusRequest = it }
            val result = am.requestAudioFocus(request)
            duckHolds += 1
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) Log.i(TAG, "duck focus refused ($result)")
        }.onFailure { Log.w(TAG, "duck focus failed: ${it.javaClass.simpleName}") }
    }

    @Synchronized
    private fun releaseDuckFocus(app: Context) {
        duckHolds = (duckHolds - 1).coerceAtLeast(0)
        if (duckHolds == 0) abandonDuckFocus(app)
    }

    /** The talk was stopped: let go of every hold at once. */
    @Synchronized
    private fun releaseAllDuckFocus(app: Context) {
        duckHolds = 0
        abandonDuckFocus(app)
    }

    private fun abandonDuckFocus(app: Context) {
        runCatching {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            duckFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        }
    }

    /** The eye's own speaker (each feature owns its own speaker, as the app always did). */
    @Volatile private var eyeSpeaker: AssistantSpeaker? = null

    private fun speaker(context: Context): AssistantSpeaker =
        eyeSpeaker ?: AssistantSpeaker(context.applicationContext).also { eyeSpeaker = it }

    private fun enableGlassesWake(context: Context) {
        val connected = runCatching { BleOperateManager.getInstance().isConnected }.getOrDefault(false)
        if (!connected) return
        if (runCatching { DeviceProfileStore.selectedClass(context) }.getOrNull() != DeviceClass.HEY_CYAN) return
        runCatching {
            // The official app keeps the onboard "Hey Cyan" detector on with this call; the wake word is in firmware.
            LargeDataHandler.getInstance().aiVoiceWake(true, true) { _, response ->
                Log.i(TAG, "wake word enabled=${response.isOpen}")
            }
        }.onFailure { Log.w(TAG, "wake word call failed: ${it.javaClass.simpleName}") }
    }

    // ---- small helpers -------------------------------------------------------------------------------------

    /** Why a look cannot start now, in the owner's words, or null when it can. */
    private fun blockedReason(context: Context): String? {
        val connected = runCatching { BleOperateManager.getInstance().isConnected }.getOrDefault(false)
        if (!connected) return "안경을 먼저 연결해 주세요."
        if (runCatching { DeviceProfileStore.selectedClass(context) }.getOrNull() != DeviceClass.HEY_CYAN) {
            return "지금 안경에서는 사진을 가져올 수 없어요."
        }
        if (GrumAiMode.choice(context) != GrumAiChoice.GRUM) return "눈으로 보기는 AI를 '구름이'로 골라야 해요. (제미나이는 아직 눈으로 못 봐요)"
        if (endpoint(context) == null) return "구름 서버 열쇠가 없어요 · 구름 서버 설정에서 한 번 넣어 주세요."
        return null
    }

    /**
     * One fresh frame from the glasses, kept under the app's cache. 1.0.27: a look is a light 768 px / 72 %
     * frame (fast upload, fast reading); a problem is the sharp 1280 px / 82 % one (small print stays legible).
     */
    private suspend fun capture(context: Context, sharp: Boolean = false): ByteArray {
        val maxEdge = if (sharp) MAX_EDGE else MAX_EDGE_FAST
        val quality = if (sharp) JPEG_QUALITY else JPEG_QUALITY_FAST
        // While the glasses' live video runs, what is on screen is what she sees (the camera is busy streaming).
        GrumLiveVideo.latestJpeg()?.let { live ->
            val small = shrink(live, maxEdge, quality)
            Log.i(TAG, "using the live video frame (${live.size}B -> ${small.size}B)")
            _state.value = _state.value.copy(photo = small)
            return small
        }
        // Video that has not delivered a frame still holds the glasses' session: let go before a photo.
        GrumLiveVideo.stopAndJoin()
        return captureStill(context, sharp, maxEdge, quality)
    }

    private suspend fun captureStill(context: Context, sharp: Boolean, maxEdge: Int, quality: Int): ByteArray = withContext(Dispatchers.IO) {
        // Small print (problems, screens) gets the sharpest thumbnail; if the glasses refuse it, the usual one.
        val photo = try {
            GlassesAiPhotoCapture(context).capture(
                quality = (if (sharp) ImageThumbnailQuality.DETAILED else ImageThumbnailQuality.CLEARER).sdkValue,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!sharp) throw e
            Log.w(TAG, "sharp shot failed, trying the usual one: ${e.javaClass.simpleName}")
            GlassesAiPhotoCapture(context).capture(quality = ImageThumbnailQuality.CLEARER.sdkValue)
        }
        if (photo.jpeg.isEmpty()) throw IllegalStateException("사진이 비어 있어요")
        val small = shrink(photo.jpeg, maxEdge, quality)
        if (small.size > MAX_IMAGE_BYTES) throw IllegalStateException("사진이 너무 커요")
        Log.i(TAG, "photo ${photo.jpeg.size}B -> ${small.size}B (${maxEdge}px q$quality)")
        runCatching { eyeCacheDir(context).resolve("eye_${System.currentTimeMillis()}.jpg").writeBytes(small) }
        _state.value = _state.value.copy(photo = small)
        small
    }

    /** Down to [maxEdge] px on the long side and JPEG [quality]; never larger than the original. */
    private fun shrink(jpeg: ByteArray, maxEdge: Int = MAX_EDGE, quality: Int = JPEG_QUALITY): ByteArray = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching jpeg
        // Already small enough and light enough (the fast look re-packs anything heavier than ~260 KB).
        val sizeCap = if (quality >= 80) 600_000 else 260_000
        if (maxOf(bounds.outWidth, bounds.outHeight) <= maxEdge && jpeg.size <= sizeCap) return@runCatching jpeg
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@runCatching jpeg
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(decoded.width, decoded.height).coerceAtLeast(1))
        val out = if (scale < 0.95f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
        } else decoded
        val baos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        if (out !== decoded) out.recycle()
        decoded.recycle()
        val res = baos.toByteArray()
        if (res.isNotEmpty() && res.size < jpeg.size) res else jpeg
    }.getOrDefault(jpeg)

    private fun stage(text: String) {
        _state.value = _state.value.copy(stage = text)
    }

    private fun eyeCacheDir(context: Context): File = File(context.cacheDir, "grum_eye").apply { mkdirs() }

    private fun stampNow(): String = runCatching {
        DateTimeFormatter.ofPattern("M월 d일 HH:mm").withZone(ZoneId.systemDefault()).format(Instant.now())
    }.getOrDefault("")

    private fun failureLine(e: Exception): String = when (e) {
        is HeyCyanPhotoReadyTimeoutException -> "안경이 사진을 보내지 않았어요. 연결을 확인하고 다시 해 주세요."
        is IllegalStateException -> when {
            e.message?.contains("thumbnail", ignoreCase = true) == true ||
                e.message?.contains("Photo command", ignoreCase = true) == true ||
                e.message?.contains("Glasses are not connected", ignoreCase = true) == true ->
                "안경 사진을 다 받지 못했어요. 잠시 뒤 다시 해 주세요."
            e.message?.contains("busy", ignoreCase = true) == true ->
                "안경이 다른 작업 중이에요. 잠시 뒤 다시 해 주세요."
            e.message?.contains("구름 서버", ignoreCase = true) == true || e.message?.contains("열쇠", ignoreCase = true) == true ->
                e.message ?: "구름 서버 설정을 확인해 주세요."
            else -> "안경 사진을 받지 못했어요. 잠시 뒤 다시 해 주세요."
        }
        else -> "잠시 뒤 다시 해 주세요."
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
