package com.fersaiyan.cyanbridge.grum

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * 구름이 눈 — the glasses camera as 구름이's eye (owner 2026-12-18: "완전 우리식대로 … 구름이 눈을 만드는거야").
 *
 * Three things, all on the phone plus the owner's own 구름 server (clover):
 * - **look()**: one tap (or the glasses' AI button through the engine) takes one frame and asks 구름이 about it
 *   (`POST /v1/glasses/live/grum-turn` — one frame + what was said → her short answer and her own voice).
 * - **remember()**: the same frame, asked to be kept, then written into her notes (`POST /v1/glasses/live/tool`
 *   `add_note` in [GrumEyeScript.MEMORY_FOLDER]). A server that cannot be reached keeps the note on the phone.
 * - **setQuiet()**: 조용한 동행 — Live stops, the glasses keep listening for their own wake word, and nothing talks
 *   until the owner calls or presses the button.
 *
 * Nothing here invents a route: the key and address are the ones the owner already saved for the 구름 server, and a
 * photo leaves the phone only as the one frame of a question he asked. Failures say what failed.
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

    /** What the 구름이 눈 section shows. Everything but [quiet] is about the last look. */
    data class EyeState(
        val busy: Boolean = false,
        /** What is happening right now ("안경으로 사진 찍는 중…"), empty when idle. */
        val stage: String = "",
        val answer: String? = null,
        val savedTitle: String? = null,
        val error: String? = null,
        val quiet: Boolean = false,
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
            )
    }

    private val _state = MutableStateFlow(EyeState())
    val state: StateFlow<EyeState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    @Volatile
    private var voicePlayer: MediaPlayer? = null

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /** Reads the saved quiet mode and the last look back (the screen was closed and reopened). */
    fun refresh(context: Context) {
        val prefs = prefs(context)
        _state.value = _state.value.copy(
            quiet = prefs.getBoolean(KEY_QUIET, false),
            answer = prefs.getString(KEY_LAST_ANSWER, null),
            savedTitle = prefs.getString(KEY_LAST_SAVED, null),
        )
    }

    fun isQuiet(context: Context): Boolean = prefs(context).getBoolean(KEY_QUIET, false)

    /** 원터치 시야 질문: take one frame and ask 구름이 about it. [asked] is what the owner said, if anything. */
    fun look(context: Context, asked: String? = null) {
        begin(context, asked = asked, remember = false)
    }

    /** 본 것 기억하기: take one frame, have 구름이 put it in a line, and keep that line in her notes. */
    fun remember(context: Context) {
        begin(context, asked = null, remember = true)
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

    // ---- the one look ---------------------------------------------------------------------------------------

    private fun begin(context: Context, asked: String?, remember: Boolean) {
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
        _state.value = _state.value.copy(busy = true, stage = "안경으로 사진 찍는 중…", error = null)
        job = scope.launch {
            try {
                runLook(app, asked = asked, remember = remember)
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

    private suspend fun runLook(context: Context, asked: String?, remember: Boolean) {
        val statement = GrumEyeScript.question(asked)
        val question = if (remember) GrumEyeScript.REMEMBER_QUESTION else statement

        val jpeg = capture(context)
        stage("구름이가 보고 있어요…")

        val turn = askGrumTurn(context, question, jpeg)
        val reply = turn?.reply ?: askChatCompletions(context, question, jpeg)
            ?: throw IllegalStateException("서버가 답을 주지 않았어요")
        val cleanReply = reply.trim()
        if (cleanReply.isEmpty()) throw IllegalStateException("빈 답이 왔어요")

        if (!remember) {
            _state.value = _state.value.copy(answer = cleanReply, busy = false, stage = "", error = null)
            prefs(context).edit().putString(KEY_LAST_ANSWER, cleanReply).apply()
            speak(context, cleanReply, turn)
            runCatching { GrumLive.log(context, statement, cleanReply) }
            return
        }

        // 본 것 기억하기: keep the line in 구름이's notes; never lose it when the server cannot take it.
        val title = GrumEyeScript.memoryTitle(stampNow())
        val body = GrumEyeScript.memoryBody(cleanReply)
        stage("기억에 남기는 중…")
        val kept = saveNote(context, title, body)
        if (!kept) keepOnPhone(context, title, body)
        val savedLabel = if (kept) title else "$title (폰에 남김)"
        _state.value = _state.value.copy(savedTitle = savedLabel, busy = false, stage = "", error = null)
        prefs(context).edit().putString(KEY_LAST_SAVED, savedLabel).apply()
        speakWithTts(context, GrumEyeScript.savedCue(cleanReply))
    }

    /** Why a look cannot start now, in the owner's words, or null when it can. */
    private fun blockedReason(context: Context): String? {
        val connected = runCatching { BleOperateManager.getInstance().isConnected }.getOrDefault(false)
        if (!connected) return "안경을 먼저 연결해 주세요."
        if (runCatching { DeviceProfileStore.selectedClass(context) }.getOrNull() != DeviceClass.HEY_CYAN) {
            return "지금 안경에서는 사진을 가져올 수 없어요."
        }
        if (endpoint(context) == null) return "구름 서버 열쇠가 없어요 · 구름 서버 설정에서 한 번 넣어 주세요."
        if (GrumAiMode.choice(context) != GrumAiChoice.GRUM) return "AI를 '구름이'로 고르면 눈으로 봐요."
        return null
    }

    /** One fresh frame from the glasses, kept under the app's cache for the memory fallback and logs. */
    private suspend fun capture(context: Context): ByteArray = withContext(Dispatchers.IO) {
        val photo = GlassesAiPhotoCapture(context).capture(quality = ImageThumbnailQuality.CLEARER.sdkValue)
        if (photo.jpeg.isEmpty() || photo.jpeg.size > MAX_IMAGE_BYTES) {
            throw IllegalStateException("사진이 비어 있거나 너무 커요")
        }
        eyeCacheDir(context).resolve("eye_${System.currentTimeMillis()}.jpg").writeBytes(photo.jpeg)
        photo.jpeg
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

    /** One frame + the words → 구름이's answer and her own voice (free, no Gemini quota). */
    private suspend fun askGrumTurn(context: Context, question: String, jpeg: ByteArray): Answer? =
        withContext(Dispatchers.IO) {
            val (base, key) = endpoint(context) ?: return@withContext null
            val body = JSONObject()
                .put("text", question)
                .put("imageBase64", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg))
                .put("mimeType", "image/jpeg")
            val request = Request.Builder()
                .url(base + "/glasses/live/grum-turn")
                .header("Authorization", "Bearer $key")
                .post(body.toString().toRequestBody(JSON_TYPE))
                .build()
            try {
                http.newCall(request).execute().use { res ->
                    val text = res.body?.string().orEmpty()
                    val json = runCatching { JSONObject(text) }.getOrNull()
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
    private suspend fun askChatCompletions(context: Context, question: String, jpeg: ByteArray): String? =
        withContext(Dispatchers.IO) {
            val file = eyeCacheDir(context).resolve("eye_question.jpg")
            runCatching {
                file.writeBytes(jpeg)
                RemoteOpenAiClient.chatCompletion(
                    context = context,
                    messages = listOf(
                        mapOf("role" to "system", "content" to "너는 구름이야. 안경으로 본 장면을 두 문장 안으로 짧게 알려 줘."),
                        mapOf("role" to "user", "content" to question),
                    ),
                    maxTokens = 300,
                    temperature = 0.4,
                    imagePaths = listOf(file.absolutePath),
                )
            }.onFailure { Log.w(TAG, "chat completions failed: ${it.javaClass.simpleName}") }.getOrNull()
        }

    /** Writes the line into 구름이's notes through the glasses tool; false when the server did not take it. */
    private suspend fun saveNote(context: Context, title: String, body: String): Boolean = withContext(Dispatchers.IO) {
        val args = JSONObject().put("title", title).put("body", body).put("folder", GrumEyeScript.MEMORY_FOLDER)
        val result = runCatching { GrumLive.runTool(context, "add_note", args) }.getOrNull()
            ?: return@withContext false
        val ok = result.optBoolean("ok", false) && result.optString("error").isEmpty()
        if (!ok) Log.w(TAG, "add_note refused: ${result.optString("error")}")
        ok
    }

    /** The note is never lost: one line per look in the app's own files. */
    private fun keepOnPhone(context: Context, title: String, body: String) {
        runCatching {
            val line = JSONObject()
                .put("at", System.currentTimeMillis())
                .put("title", title)
                .put("body", body)
                .toString()
            File(context.filesDir, LOCAL_MEMORY_FILE).appendText(line + "\n")
        }.onFailure { Log.w(TAG, "local memory write failed: ${it.javaClass.simpleName}") }
    }

    // ---- voice ---------------------------------------------------------------------------------------------

    /** 구름이's own recorded voice when the server sent one, the phone's speech otherwise. */
    private suspend fun speak(context: Context, reply: String, answer: Answer?) {
        val audio = answer?.audioBase64
        if (!audio.isNullOrBlank() && playVoice(context, audio)) return
        speakWithTts(context, GrumEyeScript.forSpeech(reply))
    }

    private suspend fun playVoice(context: Context, audioBase64: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = eyeCacheDir(context).resolve("last_voice.mp3")
                file.writeBytes(Base64.getDecoder().decode(audioBase64))
                voicePlayer?.let { runCatching { it.release() } }
                val player = MediaPlayer()
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                player.setDataSource(file.absolutePath)
                player.setOnCompletionListener { done ->
                    runCatching { done.release() }
                    if (voicePlayer === done) voicePlayer = null
                }
                player.setOnErrorListener { failed, _, _ ->
                    runCatching { failed.release() }
                    if (voicePlayer === failed) voicePlayer = null
                    true
                }
                player.prepare()
                player.start()
                voicePlayer = player
                true
            }.onFailure { Log.w(TAG, "voice playback failed: ${it.javaClass.simpleName}") }.getOrDefault(false)
        }

    private fun speakWithTts(context: Context, text: String) {
        if (text.isBlank()) return
        scope.launch {
            runCatching { speaker(context).awaitStarted() }
                .onFailure { Log.w(TAG, "speech start failed: ${it.javaClass.simpleName}") }
            runCatching { speaker(context).speakVision(text) }
                .onFailure { Log.w(TAG, "speech failed: ${it.javaClass.simpleName}") }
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

    private fun stage(text: String) {
        _state.value = _state.value.copy(stage = text)
    }

    private fun eyeCacheDir(context: Context): File = File(context.cacheDir, "grum_eye").apply { mkdirs() }

    private fun stampNow(): String = runCatching {
        DateTimeFormatter.ofPattern("M월 d일 HH:mm").withZone(ZoneId.systemDefault()).format(Instant.now())
    }.getOrDefault("")

    private fun failureLine(e: Exception): String = when (e) {
        is HeyCyanPhotoReadyTimeoutException -> "안경이 사진을 보내지 않았어요. 연결을 확인하고 다시 해 주세요."
        is IllegalStateException -> e.message ?: "다시 해 주세요."
        else -> "잠시 뒤 다시 해 주세요."
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
