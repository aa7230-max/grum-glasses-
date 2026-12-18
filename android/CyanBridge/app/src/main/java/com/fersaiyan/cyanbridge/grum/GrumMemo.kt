package com.fersaiyan.cyanbridge.grum

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

/**
 * 빠른 보컬·악상 메모: ideas said or typed on the go, kept on the phone at once (JSON lines in [FILE]) and sent to
 * 구름이's notes (folder "보컬·악상 메모") by [GrumEye.quickMemo]. Newest first.
 */
object GrumMemo {
    private const val TAG = "GrumMemo"
    const val FILE = "grum_memos.jsonl"
    private const val MAX = 200

    data class Memo(val at: Long, val title: String, val body: String)

    private val _items = MutableStateFlow<List<Memo>>(emptyList())
    val items: StateFlow<List<Memo>> = _items.asStateFlow()

    /** Reads the phone copy back (newest first). */
    fun load(context: Context) {
        val file = File(context.applicationContext.filesDir, FILE)
        val list = ArrayList<Memo>()
        runCatching {
            if (file.isFile) {
                file.readLines().takeLast(MAX).forEach { line ->
                    val o = runCatching { JSONObject(line) }.getOrNull() ?: return@forEach
                    val body = o.optString("body").trim()
                    if (body.isNotEmpty()) {
                        list.add(Memo(o.optLong("at"), o.optString("title"), body))
                    }
                }
            }
        }.onFailure { Log.w(TAG, "load failed: ${it.javaClass.simpleName}") }
        _items.value = list.reversed()
    }

    fun add(context: Context, kind: String, text: String): Boolean =
        GrumEye.quickMemo(context, text, kind)
}
