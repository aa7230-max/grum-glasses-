package com.fersaiyan.cyanbridge.ai.live

import android.content.Context
import android.util.Log
import com.fersaiyan.cyanbridge.localmodels.remote.RemoteOpenAiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Grum fork: Gemini Live runs as 구름이 (Grum). The Grum server (clover, `/v1/glasses/live/…`) mints the
 * Gemini Live token with Grum's personality, recent conversation and read-only tools in the setup, runs those
 * tools, and keeps each exchange in Grum's chat history. Audio and video frames still go phone → Gemini directly.
 *
 * Used whenever the Grum server is the active AI and has a key; otherwise the CyanBridge relay is used as before.
 */
object GrumLive {
    private const val TAG = "GrumLive"
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    /** Tools the Grum server runs for a glasses Live session (server allowlist: GLASS_LIVE_TOOLS). */
    val SERVER_TOOLS = setOf(
        "search_memory",
        "list_schedules",
        "list_notes",
        "add_note",
        "add_schedule",
        "calc_math",
        "self_check",
        "web_search",
    )

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private data class Endpoint(val base: String, val key: String)

    private fun endpoint(context: Context): Endpoint? {
        // The home screen's ✨제미나이 / 🕶️스카이 기본 choices run Live straight on Gemini, not as 구름이.
        if (!runCatching { com.fersaiyan.cyanbridge.grum.GrumAiMode.liveUsesGrum(context) }.getOrDefault(false)) return null
        if (!runCatching { RemoteOpenAiPrefs.isActive(context) }.getOrDefault(false)) return null
        // The base may have been pasted with an endpoint on the end ("…/v1/chat/completions"); paths are built from its root.
        val base = com.fersaiyan.cyanbridge.shared.ai.OpenAiCompatible.serverBaseUrl(RemoteOpenAiPrefs.getBaseUrl(context))
        val key = runCatching { RemoteOpenAiPrefs.getApiKey(context) }.getOrDefault("").trim()
        if (base.isEmpty() || key.isEmpty() || !base.startsWith("https://")) return null
        return Endpoint(base, key)
    }

    /** True when Live sessions talk to 구름이. */
    fun active(context: Context): Boolean = endpoint(context) != null

    /** The token provider for Live, or null to keep CyanBridge's relay. */
    fun tokenProvider(context: Context): GeminiLiveTokenProvider? {
        val app = context.applicationContext
        if (endpoint(app) == null) return null
        return object : GeminiLiveTokenProvider {
            override suspend fun requestToken(
                language: String,
                imagePrompt: String,
                tools: List<String>,
                renewal: LiveTokenRenewal?,
            ): LiveTokenConfig {
                val ep = endpoint(app) ?: throw IOException("구름 서버 주소나 열쇠가 없어요")
                val json = post(ep, "/glasses/live/token", JSONObject().put("language", language))
                    ?: throw IOException("구름 라이브 토큰을 받지 못했어요")
                return LiveTokenResponses.parse(json, LiveTokenModes.PRIVATE)
            }
        }
    }

    /** Runs one of [SERVER_TOOLS] on the Grum server; the reply goes back to Gemini as the tool response. */
    suspend fun runTool(context: Context, name: String, args: JSONObject): JSONObject {
        val ep = endpoint(context) ?: return JSONObject().put("result", "unavailable").put("message", "구름 서버에 연결되지 않았어요")
        return post(ep, "/glasses/live/tool", JSONObject().put("name", name).put("args", args))
            ?: JSONObject().put("result", "error").put("message", "지금은 이 도구를 쓸 수 없어요")
    }

    /** Saves one exchange (what the user said, what 구름이 answered) to Grum's chat history. Best effort. */
    suspend fun log(context: Context, said: String, reply: String) {
        if (said.isBlank() && reply.isBlank()) return
        val ep = endpoint(context) ?: return
        post(ep, "/glasses/live/log", JSONObject().put("user", said.trim()).put("reply", reply.trim()))
    }

    private suspend fun post(ep: Endpoint, path: String, body: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(ep.base + path)
            .header("Authorization", "Bearer " + ep.key)
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        try {
            http.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    // Status only: never the key, the words or the answer.
                    Log.w(TAG, "$path HTTP ${res.code}")
                    if (path.endsWith("/tool")) runCatching { JSONObject(text) }.getOrNull() else null
                } else runCatching { JSONObject(text) }.getOrNull()
            }
        } catch (e: IOException) {
            Log.w(TAG, "$path failed: ${e.javaClass.simpleName}")
            null
        }
    }
}
