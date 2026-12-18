package com.fersaiyan.cyanbridge.glasses.offlineauth.server

/**
 * Deployment configuration for the HeyCyan server-ticket auth path.
 *
 * The current vendor app (1.0.182+) no longer ships a fixed bootstrap signing key. It calls
 * `encryption/getGlassesKey` — that endpoint is exempt from the v2 signature and needs no account —
 * receives a short-lived per-session `keyId` + 43-character signing key plus a **guest JWT**, and signs
 * every subsequent request with that credential. [accountToken] is optional: when it is blank the
 * bootstrap is token-less and the session is a guest session (the default for this build).
 *
 * The path stays inert only when no base URL or app id is known ([isProvisioned] = false). Values may
 * be overridden at build time (local.properties / Gradle properties / CI secrets); [GUEST] carries the
 * vendor's public global endpoints so a default build can obtain guest credentials on its own.
 */
data class HeyCyanServerAuthConfig(
    /** AI base URL including the trailing path segment, e.g. the region-appropriate signing host. */
    val baseUrl: String,
    /** The app-identity label sent as `app` in the key request, e.g. "PrismPro". */
    val appId: String,
    /** Account token for the bootstrap; blank = guest session (no `token` header is sent). */
    val accountToken: String = "",
    /** Alternate (non-CN) region base URL, selected for non-CN accounts when non-empty. */
    val altBaseUrl: String = "",
) {
    /** True when this session bootstraps without an account token (the server issues a guest JWT). */
    val isGuest: Boolean
        get() = accountToken.isBlank()

    /** True once a base URL and app id are known; the bootstrap token is optional (guest sessions). */
    val isProvisioned: Boolean
        get() = baseUrl.isNotBlank() && appId.isNotBlank()

    /** Resolves the base URL for a given account region flag (true = non-CN/global). */
    fun baseUrlFor(global: Boolean): String =
        if (global && altBaseUrl.isNotBlank()) altBaseUrl else baseUrl

    companion object {
        /** Empty, un-provisioned config: the server-ticket path stays inert. */
        val DISABLED = HeyCyanServerAuthConfig(baseUrl = "", appId = "", accountToken = "")

        /**
         * HeyCyan's public global endpoints with the app id the glasses' firmware accepts, used as the
         * build defaults so a token-less (guest) session can be started without any credential in the
         * build. Verified live on 2026-12-18 against hw.qlifesnap.com: `encryption/getGlassesKey`
         * returns retCode 0 / signatureVersion 2 / guestJwt for exactly this app id.
         */
        const val GUEST_BASE_URL = "https://hw.qlifesnap.com/future/"

        /**
         * Alternate (non-CN region) host, used only by a session that carries an account token. It has no
         * guest path: a token-less `getGlassesKey` there answers `retCode 401 "Not logged in yet or token
         * has expired"` (verified live 2026-12-18), so [HeyCyanServerAuthClient] keeps guest sessions on
         * [GUEST_BASE_URL] whichever region is selected.
         */
        const val GUEST_ALT_BASE_URL = "https://hwapi1.qcwxwire.com/glasses/"
        const val GUEST_APP_ID = "PrismPro"

        /** Build defaults: guest session against the vendor's global endpoint. */
        val GUEST = HeyCyanServerAuthConfig(
            baseUrl = GUEST_BASE_URL,
            appId = GUEST_APP_ID,
            accountToken = "",
            altBaseUrl = GUEST_ALT_BASE_URL,
        )
    }
}
