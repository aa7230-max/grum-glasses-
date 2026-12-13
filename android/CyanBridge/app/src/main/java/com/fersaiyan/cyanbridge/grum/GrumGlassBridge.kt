package com.fersaiyan.cyanbridge.grum

import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.ContextCompat
import com.fersaiyan.cyanbridge.glasses.GlassesLinkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 구름 안경 브리지 — one window onto what the glasses give this app, so a new app the owner builds later (a camera
 * app, a note-taking app, anything that should hear the glasses) can take them without copying engine code:
 *
 * - **link state**: is the glasses connected, its name, its battery;
 * - **photo**: the last photo the glasses sent, as a file the other app can read;
 * - **question**: each spoken question the glasses asked (the button / wake word), with its text.
 *
 * The contract (also in `docs/GLASS_BRIDGE_API.md`):
 *
 * | what | how |
 * |---|---|
 * | events | broadcast [ACTION_STATE], [ACTION_PHOTO], [ACTION_QUESTION] with the extras below |
 * | current state | `content://com.seacat.grumeyes.bridge/state` → one row, column `json` |
 * | last photo | `content://com.seacat.grumeyes.bridge/photo` → `image/jpeg` |
 * | who may read | an app must hold [PERMISSION] (`<uses-permission>`), a normal permission it grants itself by declaring it |
 *
 * A consuming app needs nothing else: [GrumGlassBridgeClient] in this file does all four (copy it, or copy the file).
 * Nothing here is a secret and nothing leaves the phone: the photo is a local copy under this app's cache.
 */
object GrumGlassBridge {
    private const val TAG = "GrumGlassBridge"

    const val AUTHORITY = "com.seacat.grumeyes.bridge"
    const val PERMISSION = "com.seacat.grumeyes.permission.GLASS_BRIDGE"
    const val STATE_URI = "content://$AUTHORITY/state"
    const val PHOTO_URI = "content://$AUTHORITY/photo"

    const val ACTION_STATE = "com.seacat.grumeyes.bridge.STATE"
    const val ACTION_PHOTO = "com.seacat.grumeyes.bridge.PHOTO"
    const val ACTION_QUESTION = "com.seacat.grumeyes.bridge.QUESTION"

    /** [ACTION_STATE] / the `json` column. */
    const val EXTRA_CONNECTED = "connected"
    const val EXTRA_DEVICE_NAME = "device_name"
    const val EXTRA_BATTERY = "battery"
    /** [ACTION_PHOTO]. */
    const val EXTRA_PHOTO_URI = "photo_uri"
    const val EXTRA_PHOTO_NAME = "photo_name"
    const val EXTRA_PHOTO_TAKEN_AT = "photo_taken_at"
    /** [ACTION_QUESTION] and [EXTRA_TEXT] on it. */
    const val EXTRA_TEXT = "text"
    const val EXTRA_SOURCE = "source"
    const val EXTRA_AT = "at"

    private const val PREFS = "grum_bridge"
    private const val KEY_STATE = "state"
    private const val MAX_PHOTO_BYTES = 12L * 1024 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)

    /** Follows the link for the app's lifetime; safe to call more than once (the application calls it once). */
    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            GlassesLinkState.connected.distinctUntilChanged().collect { connected ->
                publishState(app, connected = connected)
            }
        }
        // Published at start too, so a reader that arrives before any change still sees the current link.
        publishState(app, connected = runCatching { GlassesLinkState.connected.value }.getOrDefault(false))
    }

    /** The link, as this app has it. [deviceName] and [battery] stay absent when unknown (never guessed). */
    fun publishState(context: Context, connected: Boolean, deviceName: String? = null, battery: Int? = null) {
        val state = JSONObject()
            .put(EXTRA_CONNECTED, connected)
            .put(EXTRA_AT, System.currentTimeMillis())
        deviceName?.takeIf { it.isNotBlank() }?.let { state.put(EXTRA_DEVICE_NAME, it) }
        battery?.let { state.put(EXTRA_BATTERY, it) }
        store(context, KEY_STATE, state.toString())
        send(context, Intent(ACTION_STATE).putExtra(EXTRA_AT, System.currentTimeMillis()).putExtra("json", state.toString()))
    }

    /**
     * The last photo the glasses sent: copied into this app's cache (so the content URI keeps working after the
     * original is gone) and announced. [bytes] over the cap is announced without the copy.
     */
    fun publishPhoto(context: Context, source: Uri, name: String?, takenAtMs: Long) {
        val app = context.applicationContext
        val target = File(app.cacheDir, "grum_bridge/last_photo.jpg")
        val copied = runCatching {
            target.parentFile?.mkdirs()
            app.contentResolver.openInputStream(source)?.use { input ->
                val size = target.outputStream().use { out -> copyCapped(input, out) }
                size in 1..MAX_PHOTO_BYTES
            } ?: false
        }.getOrDefault(false)
        if (!copied) runCatching { target.delete() }
        if (copied) store(app, "photo_at", takenAtMs.toString())
        if (copied) store(app, "photo_name", name.orEmpty())
        send(
            app,
            Intent(ACTION_PHOTO)
                .putExtra(EXTRA_PHOTO_URI, if (copied) PHOTO_URI else source.toString())
                .putExtra(EXTRA_PHOTO_NAME, name.orEmpty())
                .putExtra(EXTRA_PHOTO_TAKEN_AT, takenAtMs)
                .putExtra(EXTRA_AT, System.currentTimeMillis()),
        )
    }

    /** A spoken question the glasses asked, as it was understood. */
    fun publishQuestion(context: Context, text: String, source: String? = null) {
        val said = text.trim().take(500)
        if (said.isEmpty()) return
        send(
            context.applicationContext,
            Intent(ACTION_QUESTION)
                .putExtra(EXTRA_TEXT, said)
                .apply { source?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_SOURCE, it) } }
                .putExtra(EXTRA_AT, System.currentTimeMillis()),
        )
    }

    /** The last published state, or null before the first one. */
    fun lastState(context: Context): JSONObject? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STATE, null)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }

    internal fun lastPhotoFile(context: Context): File? =
        File(context.cacheDir, "grum_bridge/last_photo.jpg").takeIf { it.isFile && it.length() > 0 }

    internal fun photoMeta(context: Context): Pair<String, Long> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString("photo_name", "").orEmpty() to (prefs.getString("photo_at", "0")?.toLongOrNull() ?: 0L)
    }

    private fun store(context: Context, key: String, value: String) {
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, value).apply() }
    }

    /** Only an app that declared [PERMISSION] receives these. */
    private fun send(context: Context, intent: Intent) {
        runCatching { context.sendBroadcast(intent, PERMISSION) }
            .onFailure { Log.w(TAG, "${intent.action} not sent: ${it.javaClass.simpleName}") }
    }

    private fun copyCapped(input: InputStream, out: java.io.OutputStream): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > MAX_PHOTO_BYTES) return total
            out.write(buffer, 0, read)
        }
        return total
    }
}

/**
 * The reading side of [GrumGlassBridge]: read the state, the last photo, and follow the three events.
 *
 * Kept in the same file so it can be copied into a new app as it is:
 * ```
 * val bridge = GrumGlassBridgeClient.subscribe(context, onState = { … }, onPhoto = { uri -> … }, onQuestion = { text, _ -> … })
 * bridge.close()   // e.g. in onDestroy
 * ```
 * The app also has to declare, in its own manifest:
 * `<uses-permission android:name="com.seacat.grumeyes.permission.GLASS_BRIDGE" />`
 */
object GrumGlassBridgeClient {
    fun state(context: Context): JSONObject? = runCatching {
        context.contentResolver.query(Uri.parse(GrumGlassBridge.STATE_URI), null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            c.getString(c.getColumnIndexOrThrow("json"))
        }?.let { JSONObject(it) }
    }.getOrNull()

    fun lastPhoto(context: Context): InputStream? =
        runCatching { context.contentResolver.openInputStream(Uri.parse(GrumGlassBridge.PHOTO_URI)) }.getOrNull()

    /** Follows the events until [Closeable.close]. */
    fun subscribe(
        context: Context,
        onState: (JSONObject) -> Unit = {},
        onPhoto: (Uri) -> Unit = {},
        onQuestion: (text: String, source: String?) -> Unit = { _, _ -> },
    ): Closeable {
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    GrumGlassBridge.ACTION_STATE -> intent.getStringExtra("json")
                        ?.let { runCatching { JSONObject(it) }.getOrNull() }?.let(onState)
                    GrumGlassBridge.ACTION_PHOTO -> intent.getStringExtra(GrumGlassBridge.EXTRA_PHOTO_URI)
                        ?.let(Uri::parse)?.let(onPhoto)
                    GrumGlassBridge.ACTION_QUESTION -> onQuestion(
                        intent.getStringExtra(GrumGlassBridge.EXTRA_TEXT).orEmpty(),
                        intent.getStringExtra(GrumGlassBridge.EXTRA_SOURCE),
                    )
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(GrumGlassBridge.ACTION_STATE)
            addAction(GrumGlassBridge.ACTION_PHOTO)
            addAction(GrumGlassBridge.ACTION_QUESTION)
        }
        // Android 13+ needs the exported flag; this receiver is meant for the sending app, which holds the permission.
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        return Closeable { runCatching { app.unregisterReceiver(receiver) } }
    }
}

/**
 * [GrumGlassBridge]'s window: `state` as one JSON row and `photo` as JPEG bytes, both readable only by an app holding
 * the bridge permission. Nothing is served before the first event.
 */
class GrumGlassBridgeProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = when (uri.lastPathSegment) {
        "photo" -> "image/jpeg"
        "state" -> "application/json"
        else -> null
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val context = context ?: return null
        if (uri.lastPathSegment != "state") return null
        val state = GrumGlassBridge.lastState(context) ?: JSONObject().put(GrumGlassBridge.EXTRA_CONNECTED, false)
        val (name, at) = GrumGlassBridge.photoMeta(context)
        if (name.isNotBlank()) state.put(GrumGlassBridge.EXTRA_PHOTO_NAME, name)
        if (at > 0) state.put(GrumGlassBridge.EXTRA_PHOTO_TAKEN_AT, at)
        state.put("photo_available", GrumGlassBridge.lastPhotoFile(context) != null)
        return MatrixCursor(arrayOf("json")).apply { addRow(arrayOf(state.toString())) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val context = context ?: return null
        if (uri.lastPathSegment != "photo") return null
        if (mode != "r") return null
        val file = GrumGlassBridge.lastPhotoFile(context) ?: return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
