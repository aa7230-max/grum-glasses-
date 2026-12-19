package com.fersaiyan.cyanbridge.grum

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.util.Log
import java.util.Locale
import kotlin.math.abs

/**
 * 구름 안경 1.0.27 — 위치 읽기 (owner 2026-12-19: "위치정보 권한줘서 날씨나 일상 소통 대화 쉽고 빠르게").
 *
 * Pure android.location (no Play Services dependency): the newest last-known fix among the phone's
 * GPS / NETWORK / PASSIVE providers, kept for [TTL_MS] so a turn can attach `loc: {lat, lon}` to the
 * 구름 server without waiting for a fresh GPS lock. Without the location permission (or with no usable
 * fix) every call simply returns null — it never throws and never delays a turn.
 */
object GrumLocation {
    private const val TAG = "GrumLocation"

    /** How long a fix is reused before the LocationManager is asked again. */
    const val TTL_MS: Long = 3 * 60 * 1000L

    /** A last-known fix older than this is treated as stale and not sent. */
    const val MAX_AGE_MS: Long = 60 * 60 * 1000L

    /** Two fixes closer than this in time are ranked by accuracy instead. */
    private const val SAME_FIX_WINDOW_MS: Long = 2 * 60 * 1000L

    /** Do not poke the LocationManager more often than this when it keeps returning nothing. */
    private const val MIN_RETRY_MS: Long = 1_000L

    /**
     * One position to send with a request. [at] is when it was read into the cache (millis);
     * [ageMs] is how old the underlying system fix was at that moment.
     */
    data class Fix(val lat: Double, val lon: Double, val at: Long, val ageMs: Long = 0L)

    @Volatile private var cache: Fix? = null
    @Volatile private var lastAttemptMs: Long = 0L

    /** True when the owner granted fine or coarse location to this app. */
    fun hasPermission(context: Context): Boolean {
        val app = context.applicationContext
        val fine = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /** The cached fix, refreshed from the system when it is older than [TTL_MS]. Null without permission or fix. */
    @Synchronized
    fun cached(context: Context): Fix? {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        cache?.let { if (now - it.at <= TTL_MS) return it }
        if (!hasPermission(app)) {
            cache = null
            return null
        }
        if (now - lastAttemptMs < MIN_RETRY_MS) return cache
        lastAttemptMs = now
        val fresh = readBest(app, now)
        if (fresh != null) {
            cache = fresh
            Log.i(TAG, String.format(Locale.US, "fix %.4f,%.4f age=%dms", fresh.lat, fresh.lon, fresh.ageMs))
            return fresh
        }
        // No new fix right now: an earlier one is still useful while it is not stale.
        val old = cache
        return if (old != null && old.ageMs + (now - old.at) <= MAX_AGE_MS) old else null
    }

    /** Drops the cache (the owner turned location off, or a test wants a clean read). */
    fun clear() {
        cache = null
        lastAttemptMs = 0L
    }

    /** The newest usable fix among the enabled providers' last-known locations. */
    private fun readBest(context: Context, now: Long): Fix? = runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@runCatching null
        val enabled = runCatching { lm.getProviders(true) }.getOrNull().orEmpty()
        val providers = (enabled + listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )).distinct()
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (loc.latitude.isNaN() || loc.longitude.isNaN()) continue
            if (abs(loc.latitude) > 90.0 || abs(loc.longitude) > 180.0) continue
            val age = now - loc.time
            if (age > MAX_AGE_MS) continue
            if (best == null || better(loc, best)) best = loc
        }
        best?.let { Fix(lat = it.latitude, lon = it.longitude, at = now, ageMs = (now - it.time).coerceAtLeast(0L)) }
    }.onFailure { Log.w(TAG, "read failed: ${it.javaClass.simpleName}") }.getOrNull()

    /** Newer wins; two fixes close in time go to the more accurate one (network is usually better than passive). */
    private fun better(a: Location, b: Location): Boolean {
        val dt = a.time - b.time
        if (abs(dt) > SAME_FIX_WINDOW_MS) return dt > 0
        val aa = if (a.hasAccuracy()) a.accuracy else Float.MAX_VALUE
        val ba = if (b.hasAccuracy()) b.accuracy else Float.MAX_VALUE
        if (aa != ba) return aa < ba
        return dt > 0
    }
}
