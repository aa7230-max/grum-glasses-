package com.fersaiyan.cyanbridge.grum

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.fersaiyan.cyanbridge.glasses.GlassesSession
import com.fersaiyan.cyanbridge.glasses.GlassesSessionCoordinator
import com.fersaiyan.cyanbridge.ota.LivePreviewManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * 구름이 라이브 영상: the glasses' own Wi-Fi/RTSP video (the same headless path Walking Aid uses), shown on the
 * full-screen live page and used as 구름이's eye while it runs. Frames arrive on a worker thread; the screen
 * keeps one frame about every [SHOW_EVERY_MS] and the rest are dropped at once.
 * If the video cannot start, [status] says why and the talk goes on with the BLE photo.
 */
object GrumLiveVideo {
    private const val TAG = "GrumLiveVideo"
    private const val SHOW_EVERY_MS = 200L
    private const val JPEG_QUALITY = 85

    private val _frame = MutableStateFlow<Bitmap?>(null)
    val frame: StateFlow<Bitmap?> = _frame.asStateFlow()

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    @Volatile
    private var lastShownAt = 0L

    /** Video is on and a frame has arrived lately. */
    val isLive: Boolean get() = job?.isActive == true && _frame.value != null

    fun start(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        _status.value = "안경 영상 연결 중…"
        job = scope.launch {
            val lease = GlassesSessionCoordinator.tryAcquireLease(GlassesSession.LIVE_PREVIEW)
            if (lease == null) {
                _status.value = "다른 전송이 끝나면 영상을 켤 수 있어요 (사진으로 대화해요)"
                return@launch
            }
            var manager: LivePreviewManager? = null
            val finished = CompletableDeferred<Unit>()
            try {
                val m = LivePreviewManager(app).also { manager = it }
                m.startFrames(::onFrame) { finished.complete(Unit) }
                finished.await()
                _status.value = m.uiState.value.detail.ifBlank { "안경 영상이 멈췄어요 (사진으로 대화해요)" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "live video failed: ${e.javaClass.simpleName}: ${e.message}")
                _status.value = "영상을 못 켰어요 (사진으로 대화해요)"
            } finally {
                withContext(NonCancellable) {
                    try {
                        manager?.stopAndJoin()
                    } finally {
                        manager?.release()
                        GlassesSessionCoordinator.release(lease)
                        _frame.value = null
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _status.value = ""
    }

    /** Stops the video and waits until the glasses' session is free again (a photo needs it). */
    suspend fun stopAndJoin() {
        val j = job
        job = null
        _status.value = ""
        j?.cancelAndJoin()
    }

    private fun onFrame(bitmap: Bitmap) {
        val now = System.currentTimeMillis()
        if (now - lastShownAt < SHOW_EVERY_MS) {
            bitmap.recycle()
            return
        }
        lastShownAt = now
        if (_status.value != "안경 영상 보는 중") _status.value = "안경 영상 보는 중"
        // The shown frame is never recycled here: the screen may still be drawing it.
        _frame.value = bitmap
    }

    /** The frame on screen right now as a JPEG, or null when no video is running. */
    suspend fun latestJpeg(): ByteArray? {
        val bitmap = _frame.value ?: return null
        if (job?.isActive != true) return null
        return withContext(Dispatchers.Default) {
            runCatching {
                ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }.toByteArray()
            }.getOrNull()
        }
    }
}
