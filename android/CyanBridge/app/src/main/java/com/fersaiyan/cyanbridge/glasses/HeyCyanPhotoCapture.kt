package com.fersaiyan.cyanbridge.glasses

import android.util.Log
import com.oudmon.ble.base.bluetooth.BleOperateManager
import com.oudmon.ble.base.communication.LargeDataHandler
import com.oudmon.ble.base.communication.bigData.resp.GlassesDeviceNotifyListener
import com.oudmon.ble.base.communication.bigData.resp.GlassesDeviceNotifyRsp
import com.fersaiyan.cyanbridge.shared.devices.DeviceClass
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

class HeyCyanPhotoReadyTimeoutException : IllegalStateException("Glasses did not confirm a fresh photo")

/** One capture owner, fresh-photo waiter and thumbnail receiver for background consumers. */
object HeyCyanPhotoCapture {
    private val owner = HeyCyanCaptureOwner()
    fun isActive(): Boolean = owner.isActive()

    data class Photo(val jpeg: ByteArray, val commandAtMs: Long, val photoReadyAtMs: Long)

    suspend fun capture(quality: Int, settleMs: Long = 250, shutter: Boolean = true): Photo =
        owner.capture(quality, settleMs, shutter)

    /** Only call in response to an unowned, fresh physical-photo notification. */
    suspend fun receiveHardwarePhoto(): ByteArray = owner.receiveHardwarePhoto()
}

internal class HeyCyanCaptureOwner(
    private val connected: () -> Boolean = { BleOperateManager.getInstance().isConnected },
    private val configure: (Int) -> Unit = { quality ->
        val q = quality.toByte()
        LargeDataHandler.getInstance().glassesControl(byteArrayOf(2, 1, 6, q, q)) { _, _ -> }
    },
    private val trigger: () -> Unit = {
        LargeDataHandler.getInstance().glassesControl(byteArrayOf(2, 1, 1)) { _, _ -> }
    },
    private val listen: ((Long) -> Unit) -> Unit = { onReady ->
        val sdk = LargeDataHandler.getInstance()
        val listener = object : GlassesDeviceNotifyListener() {
            override fun parseData(cmdType: Int, response: GlassesDeviceNotifyRsp) {
                if (response.loadData.size > 6 && response.loadData[6].toInt() == 0x02) {
                    onReady(System.currentTimeMillis())
                }
            }
        }
        sdk.addOutDeviceListener(7_104, listener)
    },
    private val unlisten: () -> Unit = { LargeDataHandler.getInstance().removeOutDeviceListener(7_104) },
    private val receive: (suspend (Long) -> ByteArray)? = null,
    private val photoReadyTimeoutMs: Long = 5_000,
    /** Pause between thumbnail retries; grows with each attempt. */
    private val retryDelayMs: Long = 450,
    /** How many times one capture asks for the thumbnail again (the last tries a fresh shutter). */
    private val maxThumbnailAttempts: Int = 3,
    /** Extra settle added to every retry so a busy BLE link can finish its last packet. */
    private val settleStepMs: Long = 300,
) {
    private val active = AtomicBoolean(false)
    fun isActive(): Boolean = active.get()

    suspend fun capture(quality: Int, settleMs: Long, shutter: Boolean): HeyCyanPhotoCapture.Photo =
        withPermit { permit ->
            val ready = java.util.concurrent.atomic.AtomicReference(CompletableDeferred<Long>())
            val started = System.currentTimeMillis()
            try {
                require(quality in 0..5)
                listen { ready.get()?.complete(it) }
                check(GlassesSessionCoordinator.isBackgroundCommandActive(permit))
                if (receive == null) com.fersaiyan.cyanbridge.devices.heycyan.HeyCyanLinkTuning.beforePhoto()
                configure(quality)
                if (shutter) {
                    delay(250)
                    check(GlassesSessionCoordinator.isBackgroundCommandActive(permit))
                    trigger()
                }
                var readyAt = withTimeoutOrNull(photoReadyTimeoutMs) { ready.get().await() }
                    ?: throw HeyCyanPhotoReadyTimeoutException()
                check(GlassesSessionCoordinator.isBackgroundCommandActive(permit))
                var lastError: Exception? = null
                for (attempt in 0 until maxThumbnailAttempts.coerceAtLeast(1)) {
                    if (attempt > 0) {
                        Log.w(TAG, "thumbnail retry $attempt/${maxThumbnailAttempts - 1} after ${lastError?.message}")
                        delay(retryDelayMs * attempt)
                        check(GlassesSessionCoordinator.isBackgroundCommandActive(permit))
                        if (shutter) {
                            // The glasses may have closed the thumbnail session of this shot: take the next
                            // photo and use that frame instead of failing the whole look.
                            val next = CompletableDeferred<Long>()
                            ready.set(next)
                            delay(250)
                            check(GlassesSessionCoordinator.isBackgroundCommandActive(permit))
                            trigger()
                            withTimeoutOrNull(photoReadyTimeoutMs) { next.await() }?.let { readyAt = it }
                        }
                    }
                    try {
                        val jpeg = receiveThumbnail(settleMs + attempt * settleStepMs, permit)
                        return@withPermit HeyCyanPhotoCapture.Photo(jpeg, started, readyAt)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                    }
                }
                throw lastError ?: IllegalStateException("Glasses thumbnail transfer failed")
            } finally {
                unlisten()
            }
        }

    suspend fun receiveHardwarePhoto(): ByteArray = withPermit { permit ->
        var lastError: Exception? = null
        for (attempt in 0 until 2) {
            if (attempt > 0) delay(retryDelayMs)
            try {
                return@withPermit receiveThumbnail(250 + attempt * settleStepMs, permit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Glasses thumbnail transfer failed")
    }

    private suspend fun receiveThumbnail(settleMs: Long, permit: BackgroundGlassesCommandPermit): ByteArray =
        receive?.invoke(settleMs) ?: HeyCyanThumbnailReceiver(
            valid = { GlassesSessionCoordinator.isBackgroundCommandActive(permit) },
            // Packets are matched by index, so a short quiet window is enough before handing the photo on.
            quietMs = 200,
            resume = com.fersaiyan.cyanbridge.devices.heycyan.HeyCyanLinkTuning.resumeFetch(),
        ).receive(settleMs)

    private suspend fun <T> withPermit(block: suspend (BackgroundGlassesCommandPermit) -> T): T {
        check(connected()) { "Glasses are not connected" }
        return GlassesPhotoCapture.withCapture(DeviceClass.HEY_CYAN) { lease ->
            val claimed = active.compareAndSet(false, true)
            try {
                check(claimed) { "Photo capture is already active" }
                block(lease.permit)
            } finally {
                if (claimed) active.set(false)
            }
        }
    }

    private companion object {
        const val TAG = "HeyCyanPhoto"
    }
}
