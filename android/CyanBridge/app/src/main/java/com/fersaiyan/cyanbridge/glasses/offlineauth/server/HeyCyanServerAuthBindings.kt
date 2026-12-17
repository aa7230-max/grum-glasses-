package com.fersaiyan.cyanbridge.glasses.offlineauth.server

import com.fersaiyan.cyanbridge.BuildConfig
import com.fersaiyan.cyanbridge.shared.prefs.AppPrefs

/**
 * Android bindings for the server-ticket auth path: the prefs-backed ticket store and the build-time
 * configuration. Kept out of the pure classes so those stay JVM-unit-testable.
 */

/** [HeyCyanTicketCache.Store] backed by the app preferences (ticket = server signature, not a secret). */
class PrefsTicketStore : HeyCyanTicketCache.Store {
    override fun read(mac: String): String? = AppPrefs.DeviceProfile.serverAuthTicket[mac].get()
    override fun write(mac: String, value: String) = AppPrefs.DeviceProfile.serverAuthTicket[mac].set(value)
    override fun remove(mac: String) = AppPrefs.DeviceProfile.serverAuthTicket[mac].set(null)
}

/**
 * Reads the HeyCyan auth configuration. A build property (or CI secret) overrides each field; when the
 * base URL / app id are not supplied the vendor's public global endpoints and app id
 * ([HeyCyanServerAuthConfig.GUEST]) are used, so a stock build obtains **guest** credentials from the
 * vendor's own signing server with nothing baked in but public URLs. A real account token in
 * `HEYCYAN_AUTH_TOKEN` still switches the session to account-bound.
 */
object HeyCyanServerAuthConfigProvider {
    fun fromBuildConfig(): HeyCyanServerAuthConfig {
        val base = BuildConfig.HEYCYAN_AUTH_BASE_URL.ifBlank { HeyCyanServerAuthConfig.GUEST_BASE_URL }
        val alt = BuildConfig.HEYCYAN_AUTH_ALT_BASE_URL.ifBlank { HeyCyanServerAuthConfig.GUEST_ALT_BASE_URL }
        val appId = BuildConfig.HEYCYAN_AUTH_APP_ID.ifBlank { HeyCyanServerAuthConfig.GUEST_APP_ID }
        // Blank token = token-less guest bootstrap: getGlassesKey then answers with a guest JWT that the
        // signed device-auth requests present. No per-install identity is minted for a guest session,
        // because the server ignores an unrecognised token anyway (verified live 2026-12-18).
        val token = BuildConfig.HEYCYAN_AUTH_TOKEN.trim()
        return HeyCyanServerAuthConfig(
            baseUrl = base,
            altBaseUrl = alt,
            appId = appId,
            accountToken = token,
        )
    }

    /** True when both the manual pref is on and the endpoints/app id are known (the default build). */
    fun isActive(): Boolean =
        AppPrefs.DeviceProfile.serverTicketAuthEnabled.get() && fromBuildConfig().isProvisioned

    /**
     * The token sent to getGlassesKey: a real account token baked in at build time, otherwise blank (guest
     * session). Kept for callers that want to log which mode the build runs in.
     */
    fun deviceToken(): String = BuildConfig.HEYCYAN_AUTH_TOKEN.trim()
}
