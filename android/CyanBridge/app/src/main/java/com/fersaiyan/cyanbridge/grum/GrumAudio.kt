package com.fersaiyan.cyanbridge.grum

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * 음향 조절 칸 — the phone's output (and so the glasses) made to fit the owner's ear:
 * - **volume**: [AudioManager.STREAM_MUSIC] (0..max)
 * - **equalizer**: five hand sliders at 60 Hz · 230 Hz · 910 Hz · 3.6 kHz · 14 kHz (0..100, 50 = 0 dB, ±[EQ_RANGE_DB] dB).
 *   Runs on [DynamicsProcessing] (multi-band post-EQ + input gain + limiter) with a [LoudnessEnhancer] makeup;
 *   the old [Equalizer] (±15 dB at best, often ignored by Bluetooth outputs) is only the fallback.
 * - **공간감**: [Virtualizer] strength 0..100
 * - **저음 탄탄**: [BassBoost] strength 0..100
 * - four presets (기본 · 보컬 선명 · 공간감 넓게 · 저음 탄탄); touching any slider makes it "직접 조절".
 *
 * Everything is guarded: some phones refuse an effect on the output mix (session 0) — the screen then says so
 * instead of pretending. Nothing is charged, nothing leaves the phone; the settings stay in SharedPreferences.
 */
object GrumAudio {
    private const val TAG = "GrumAudio"
    private const val PREFS = "grum_audio"
    private const val KEY_PRESET = "preset"
    private const val KEY_BANDS = "bands"
    private const val KEY_SPACE = "space"
    private const val KEY_BASS = "bass"

    /** Slider 0 / 100 map to -/+ this many dB, so a full slider is plainly audible on a Bluetooth output. */
    const val EQ_RANGE_DB = 15f

    /** The five slider bands in Hz — the labels the screen shows. */
    val BAND_HZ: List<Int> = listOf(60, 230, 910, 3600, 14000)
    val BAND_LABELS: List<String> = listOf("60", "230", "910", "3.6k", "14k")

    data class Preset(val bands: List<Int>, val space: Int, val bass: Int)

    val PRESET_NAMES: List<String> = listOf("기본", "보컬 선명", "공간감 넓게", "저음 탄탄")
    val PRESETS: Map<String, Preset> = mapOf(
        "기본" to Preset(listOf(50, 50, 50, 50, 50), 0, 0),
        "보컬 선명" to Preset(listOf(45, 56, 66, 62, 52), 10, 10),
        "공간감 넓게" to Preset(listOf(55, 45, 45, 55, 65), 80, 20),
        "저음 탄탄" to Preset(listOf(76, 62, 45, 45, 40), 20, 70),
    )
    const val CUSTOM = "직접 조절"

    data class AudioState(
        val volume: Int = 0,
        val maxVolume: Int = 15,
        val preset: String = "기본",
        val bands: List<Int> = listOf(50, 50, 50, 50, 50),
        /** 공간감 (Virtualizer) 0..100 */
        val space: Int = 0,
        /** 저음 탄탄 (BassBoost) 0..100 */
        val bass: Int = 0,
        val eqAvailable: Boolean = false,
        val spaceAvailable: Boolean = false,
        val bassAvailable: Boolean = false,
        val bandCount: Int = 5,
        val bandLevelRange: Pair<Int, Int> = -1500 to 1500,
        val error: String? = null,
        /** What was switched on, in the owner's words. */
        val status: String = "",
    )

    private val _state = MutableStateFlow(AudioState())
    val state: StateFlow<AudioState> = _state.asStateFlow()

    private var audioManager: AudioManager? = null
    private var equalizer: Equalizer? = null
    private var dynamics: DynamicsProcessing? = null
    private var loudness: LoudnessEnhancer? = null
    private var virtualizer: Virtualizer? = null
    private var bassBoost: BassBoost? = null
    private var bandMap: IntArray? = null

    /** Creates (once) the audio effects and reads the current volume and saved settings. */
    fun init(context: Context) {
        val app = context.applicationContext
        val am = runCatching { app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
        if (am == null) {
            _state.value = _state.value.copy(error = "이 폰의 소리 조절을 열지 못했어요.")
            return
        }
        audioManager = am
        loadSaved(app)
        _state.value = _state.value.copy(
            volume = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0),
            maxVolume = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(15).coerceAtLeast(1),
        )
        ensureEffects(am)
        applyAll()
        _state.value = _state.value.copy(
            status = if (dynamics != null) "소리 처리 켜짐 (±15dB). 바꾼 뒤 '소리 들어보기'로 바로 들어 보세요." else "이 폰은 소리 전체에는 처리를 못 걸어요. '소리 들어보기'에서만 들려요. 볼륨은 그대로 써요.",
        )
    }

    private fun loadSaved(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val preset = p.getString(KEY_PRESET, "기본") ?: "기본"
        val bands = parseBands(p.getString(KEY_BANDS, null)) ?: PRESETS[preset]?.bands ?: listOf(50, 50, 50, 50, 50)
        _state.value = _state.value.copy(
            preset = preset,
            bands = bands,
            space = p.getInt(KEY_SPACE, PRESETS[preset]?.space ?: 0).coerceIn(0, 100),
            bass = p.getInt(KEY_BASS, PRESETS[preset]?.bass ?: 0).coerceIn(0, 100),
        )
    }

    private fun parseBands(raw: String?): List<Int>? = runCatching {
        if (raw.isNullOrBlank()) return@runCatching null
        val arr = JSONArray(raw)
        if (arr.length() != 5) return@runCatching null
        List(5) { i -> arr.optInt(i, 50).coerceIn(0, 100) }
    }.getOrNull()

    private fun save(context: Context) {
        val s = _state.value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRESET, s.preset)
            .putString(KEY_BANDS, JSONArray(s.bands).toString())
            .putInt(KEY_SPACE, s.space)
            .putInt(KEY_BASS, s.bass)
            .apply()
    }

    private fun ensureEffects(am: AudioManager) {
        if (dynamics != null || equalizer != null || virtualizer != null || bassBoost != null) return
        // Audio session 0 = the output mix, so the effect colours every player (music, 구름이 voice, TTS).
        val session = 0
        var err: String? = null

        runCatching { buildDynamics(session) }
            .onSuccess { dp ->
                dynamics = dp
                _state.value = _state.value.copy(
                    eqAvailable = true,
                    bandLevelRange = (-EQ_RANGE_DB * 100).toInt() to (EQ_RANGE_DB * 100).toInt(),
                )
            }
            .onFailure { Log.w(TAG, "DynamicsProcessing unavailable: ${it.javaClass.simpleName}") }
        runCatching { LoudnessEnhancer(session) }
            .onSuccess { loudness = it }
            .onFailure { Log.w(TAG, "LoudnessEnhancer unavailable: ${it.javaClass.simpleName}") }

        if (dynamics == null) runCatching { Equalizer(0, session) }
            .onSuccess { eq ->
                equalizer = eq
                val range = runCatching { eq.bandLevelRange }.getOrNull()
                val count = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
                val map = IntArray(5)
                if (count > 0) {
                    for (i in 0 until 5) {
                        var best = 0
                        var bestDiff = Long.MAX_VALUE
                        for (b in 0 until count) {
                            val hz = runCatching { eq.getCenterFreq(b.toShort()).toLong() / 1000 }.getOrDefault(1000)
                            val d = kotlin.math.abs(hz - BAND_HZ[i])
                            if (d < bestDiff) { bestDiff = d; best = b }
                        }
                        map[i] = best
                    }
                    bandMap = map
                    _state.value = _state.value.copy(
                        eqAvailable = true,
                        bandLevelRange = if (range != null && range.size >= 2) range[0].toInt() to range[1].toInt() else (-1500 to 1500),
                    )
                }
            }
            .onFailure {
                Log.w(TAG, "Equalizer unavailable: ${it.javaClass.simpleName}")
                if (err == null) err = "이 폰은 이퀄라이저를 지원하지 않아요."
            }

        runCatching { Virtualizer(0, session) }
            .onSuccess { v ->
                virtualizer = v
                _state.value = _state.value.copy(spaceAvailable = true)
            }
            .onFailure { Log.w(TAG, "Virtualizer unavailable: ${it.javaClass.simpleName}") }

        runCatching { BassBoost(0, session) }
            .onSuccess { b ->
                bassBoost = b
                _state.value = _state.value.copy(bassAvailable = true)
            }
            .onFailure { Log.w(TAG, "BassBoost unavailable: ${it.javaClass.simpleName}") }

        if (err != null && _state.value.error == null) _state.value = _state.value.copy(error = err)
    }

    /** Band upper edges (Hz) of the five sliders: each centre sits between its edges. */
    private val EDGE_HZ = floatArrayOf(120f, 450f, 1800f, 7000f, 20000f)

    private fun buildDynamics(session: Int): DynamicsProcessing = buildDynamicsFor(session)

    private fun buildDynamicsFor(session: Int): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
            false, 0, false, 0, true, EDGE_HZ.size, true,
        ).build()
        val dp = DynamicsProcessing(0, session, config)
        dp.enabled = true
        return dp
    }

    private fun sliderDb(v: Int): Float = (v - 50) / 50f * EQ_RANGE_DB

    /** Writes the five bands, pre-gain, limiter and loudness lift into one DynamicsProcessing (the mix's or a preview's). */
    private fun applyDynamics(dp: DynamicsProcessing, le: LoudnessEnhancer?, s: AudioState) {
        // 저음 탄탄 also lifts the lowest two bands, so the bass slider is felt even on a small driver.
        val extra = floatArrayOf(s.bass / 100f * 9f, s.bass / 100f * 4f, 0f, 0f, 0f)
        var peak = 0f
        for (i in 0 until EDGE_HZ.size) {
            val gain = (sliderDb(s.bands.getOrElse(i) { 50 }) + extra[i]).coerceIn(-EQ_RANGE_DB - 9f, EQ_RANGE_DB + 9f)
            peak = maxOf(peak, gain)
            dp.setPostEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, EDGE_HZ[i], gain))
        }
        // Pre-gain eats the headroom a boost needs, the limiter (-1 dB) catches what is left.
        dp.setInputGainAllChannelsTo(-(peak * 0.5f).coerceAtLeast(0f))
        dp.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f))
        dp.enabled = true
        // Make the lost level back up so a boosted preset is louder, not just different.
        le?.let { l -> l.setTargetGain((peak * 0.5f * 100f).toInt().coerceIn(0, 1500)); l.enabled = peak > 0f }
    }

    /**
     * 들어보기: a short low–mid–high tone played on the app's own audio session with the current settings,
     * so a change is heard at once (effects on the shared output mix are not honoured by every phone).
     */
    fun preview() {
        val s = _state.value
        previewJob?.interrupt()
        previewJob = Thread {
            var track: android.media.AudioTrack? = null
            var dp: DynamicsProcessing? = null
            var le: LoudnessEnhancer? = null
            try {
                val rate = 44100
                val seg = rate / 2
                val pcm = ShortArray(seg * 3)
                val freqs = doubleArrayOf(90.0, 1000.0, 6000.0)
                for (k in 0 until 3) for (n in 0 until seg) {
                    val fade = minOf(1.0, minOf(n, seg - n) / 800.0)
                    pcm[k * seg + n] = (Math.sin(2 * Math.PI * freqs[k] * n / rate) * 9000 * fade).toInt().toShort()
                }
                track = android.media.AudioTrack.Builder()
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                    )
                    .setAudioFormat(
                        android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build(),
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(android.media.AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                dp = runCatching { buildDynamicsFor(track.audioSessionId) }.getOrNull()
                le = runCatching { LoudnessEnhancer(track.audioSessionId) }.getOrNull()
                dp?.let { applyDynamics(it, le, s) }
                track.play()
                Thread.sleep(1700)
            } catch (e: InterruptedException) {
                // a newer preview replaced this one
            } catch (e: Exception) {
                Log.w(TAG, "preview failed: ${e.javaClass.simpleName}")
            } finally {
                runCatching { track?.stop() }
                runCatching { track?.release() }
                runCatching { dp?.release() }
                runCatching { le?.release() }
            }
        }.also { it.isDaemon = true; it.start() }
    }

    @Volatile
    private var previewJob: Thread? = null

    /** Pushes the current state into the audio effects. */
    private fun applyAll() {
        val s = _state.value
        runCatching { dynamics?.let { applyDynamics(it, loudness, s) } }
            .onFailure { Log.w(TAG, "dynamics apply failed: ${it.javaClass.simpleName}") }

        runCatching {
            val eq = equalizer ?: return@runCatching
            val map = bandMap ?: return@runCatching
            val (lo, hi) = s.bandLevelRange
            for (i in 0 until minOf(5, s.bands.size)) {
                val level = lo + ((hi - lo).toLong() * s.bands[i] / 100L).toInt()
                eq.setBandLevel(map[i].toShort(), level.coerceIn(lo, hi).toShort())
            }
            eq.enabled = true
        }.onFailure { Log.w(TAG, "eq apply failed: ${it.javaClass.simpleName}") }

        runCatching {
            val v = virtualizer ?: return@runCatching
            v.setStrength((s.space * 10).coerceIn(0, 1000).toShort())
            v.enabled = s.space > 0
        }.onFailure { Log.w(TAG, "virtualizer apply failed: ${it.javaClass.simpleName}") }

        runCatching {
            val b = bassBoost ?: return@runCatching
            b.setStrength((s.bass * 10).coerceIn(0, 1000).toShort())
            b.enabled = s.bass > 0
        }.onFailure { Log.w(TAG, "bass apply failed: ${it.javaClass.simpleName}") }
    }

    fun setVolume(context: Context, value: Int) {
        val am = audioManager ?: return
        val max = _state.value.maxVolume
        val v = value.coerceIn(0, max)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
            .onFailure { Log.w(TAG, "setVolume failed: ${it.javaClass.simpleName}") }
        _state.value = _state.value.copy(volume = v)
    }

    /** Re-reads the phone's current volume (the volume keys changed it). */
    fun refreshVolume() {
        val am = audioManager ?: return
        val v = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: return
        if (v != _state.value.volume) _state.value = _state.value.copy(volume = v)
    }

    fun applyPreset(context: Context, name: String) {
        val p = PRESETS[name] ?: return
        _state.value = _state.value.copy(preset = name, bands = p.bands, space = p.space, bass = p.bass, error = null)
        applyAll()
        save(context)
    }

    fun setBand(context: Context, index: Int, value: Int) {
        if (index !in 0 until 5) return
        val bands = _state.value.bands.toMutableList()
        bands[index] = value.coerceIn(0, 100)
        _state.value = _state.value.copy(bands = bands, preset = CUSTOM)
        applyAll()
        save(context)
    }

    fun setSpace(context: Context, value: Int) {
        _state.value = _state.value.copy(space = value.coerceIn(0, 100), preset = CUSTOM)
        applyAll()
        save(context)
    }

    fun setBass(context: Context, value: Int) {
        _state.value = _state.value.copy(bass = value.coerceIn(0, 100), preset = CUSTOM)
        applyAll()
        save(context)
    }

    /** Frees the audio effects (the Activity is gone). */
    fun release() {
        runCatching { dynamics?.release() }
        runCatching { loudness?.release() }
        dynamics = null
        loudness = null
        runCatching { equalizer?.release() }
        runCatching { virtualizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        virtualizer = null
        bassBoost = null
        bandMap = null
    }
}
