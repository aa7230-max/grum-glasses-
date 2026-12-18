package com.fersaiyan.cyanbridge.grum

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * 실시간 채팅창: everything said through the glasses (눈·문제·기억) and every message typed here, in one log.
 * Kept on the phone as JSON lines ([FILE], newest last) so the tab shows the history after a restart.
 */
object GrumChat {
    private const val TAG = "GrumChat"
    private const val FILE = "grum_chat.jsonl"
    private const val MAX = 200

    data class Msg(val at: Long, val fromUser: Boolean, val text: String, val tag: String = "")

    data class ChatState(
        val messages: List<Msg> = emptyList(),
        val sending: Boolean = false,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(ChatState())
    val state: StateFlow<ChatState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sendJob: Job? = null

    /** Reads the phone copy back. */
    fun load(context: Context) {
        val file = File(context.applicationContext.filesDir, FILE)
        val list = ArrayList<Msg>()
        runCatching {
            if (file.isFile) {
                file.readLines().takeLast(MAX).forEach { line ->
                    val o = runCatching { JSONObject(line) }.getOrNull() ?: return@forEach
                    val text = o.optString("t").trim()
                    if (text.isNotEmpty()) list.add(Msg(o.optLong("at"), o.optBoolean("u"), text, o.optString("tag")))
                }
            }
        }.onFailure { Log.w(TAG, "load failed: ${it.javaClass.simpleName}") }
        _state.value = _state.value.copy(messages = list)
    }

    /** Adds one line to the log (called by the eye's talk and by [send]). */
    fun append(context: Context, fromUser: Boolean, text: String, tag: String = "") {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val app = context.applicationContext
        val msg = Msg(System.currentTimeMillis(), fromUser, clean, tag)
        runCatching {
            val line = JSONObject().put("at", msg.at).put("u", fromUser).put("t", clean).put("tag", tag).toString()
            File(app.filesDir, FILE).appendText(line + "\n")
        }.onFailure { Log.w(TAG, "append failed: ${it.javaClass.simpleName}") }
        _state.value = _state.value.copy(messages = (_state.value.messages + msg).takeLast(MAX))
    }

    fun clear(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE).delete() }
        _state.value = _state.value.copy(messages = emptyList(), error = null)
    }

    fun dismissError() {
        _state.value = _state.value.copy(error = null)
    }

    /** Sends a typed message to 구름이 (text only, same free window, recent lines as history). */
    fun send(context: Context, text: String) {
        val app = context.applicationContext
        val clean = text.trim()
        if (clean.isEmpty() || _state.value.sending) return
        append(app, fromUser = true, text = clean, tag = "나")
        _state.value = _state.value.copy(sending = true, error = null)
        val history = _state.value.messages.dropLast(1).takeLast(6).map { it.fromUser to it.text }
        sendJob = scope.launch {
            try {
                val reply = GrumEye.askText(app, clean, history).trim()
                if (reply.isNotEmpty()) append(app, fromUser = false, text = reply, tag = "구름")
                _state.value = _state.value.copy(sending = false)
            } catch (e: Exception) {
                Log.w(TAG, "send failed: ${e.javaClass.simpleName}")
                _state.value = _state.value.copy(
                    sending = false,
                    error = "답을 받지 못했어요. " + (e.message?.take(60) ?: "연결을 확인해 주세요."),
                )
            }
        }
    }
}
