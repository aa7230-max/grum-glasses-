package com.fersaiyan.cyanbridge.glasses.offlineauth.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.spec.MGF1ParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * OkHttp client for the HeyCyan device-auth signing endpoints, building the request envelope the
 * endpoints require:
 *
 *  - Bootstrap `POST {base}encryption/getGlassesKey` with our generated RSA-2048 public key and the
 *    configured app id. That endpoint is exempt from the v2 signature and needs no account: with a
 *    blank [HeyCyanServerAuthConfig.accountToken] no `token` header is sent and the server issues a
 *    **guest** session (a `guestJwt` + `guestId` alongside the key material). It returns a per-session
 *    key id, an RSA-OAEP-wrapped AES key, and an AES-GCM-wrapped 43-character signing key, which we
 *    unwrap with the in-memory private key.
 *  - `POST {base}sdk/ai/device/ticket` (and `.../device/auth`) with a **plaintext JSON** body
 *    `{"mac","challenge"}` and the signed headers from [HeyCyanRequestSigner]. Guest sessions present
 *    the issued `guestJwt` as `token` and, for the offline ticket endpoint, the `guestId` as
 *    `X-Guest-Id` (verified live on 2026-12-18: without `X-Guest-Id` that endpoint answers 401
 *    "Login JWT required", with it 200 + a 48 h `ticketSignature`). Response is plaintext JSON
 *    `DeviceAuthData`; `signature`/`ticketSignature` base64-decode to the 256-byte RSA signature.
 *
 * No HeyCyan secret is ever hard-coded here: the signing key is issued at runtime by getGlassesKey and
 * kept only in memory. A build-time account token is optional; without one the chain starts as a
 * token-less guest session.
 *
 * Which host is used matters: the alternate (region) host `hwapi1.qcwxwire.com/glasses/` has no guest
 * path — it answers even `getGlassesKey` with `retCode 401 "Not logged in yet or token has expired"`
 * (verified live 2026-12-18), which used to surface in the app as a bare `server-error:TOKEN_REJECTED`.
 * A token-less session therefore always talks to [HeyCyanServerAuthConfig.baseUrl], and only a session
 * with an account token resolves the region host.
 *
 * Every step is reported through [logger] (the app wires it to logcat `HeyCyanOfflineAuth`). Tokens are
 * never logged themselves: only their length and a six-character prefix.
 *
 * NOTE: the RSA unwrap uses `RSA/ECB/OAEPWithSHA-256AndMGF1Padding`; the MGF1 inner digest is
 * parameterized by [oaepMgf1Digest] (default SHA-1). Change it if a deployment requires SHA-256.
 */
class HeyCyanServerAuthClient(
    private val config: HeyCyanServerAuthConfig,
    private val globalRegion: Boolean = true,
    private val http: OkHttpClient = OkHttpClient(),
    private val oaepMgf1Digest: String = "SHA-1",
    /**
     * Diagnostics sink for the auth chain. The coordinator wires it to logcat; the pure JVM tests leave
     * it empty ([android.util.Log] is not available outside the app). It never receives token material.
     */
    private val logger: (String) -> Unit = {},
) : HeyCyanServerAuthApi {

    /**
     * A provisioned session together with the base URL that issued it. Kept as a pair because the guest
     * fallback (an account token the server refused) switches to the token-less host mid-flight, and the
     * signed request must go to the host that issued the credential.
     */
    private class Session(val creds: HeyCyanAppCredentials, val baseUrl: String)

    @Volatile private var session: Session? = null

    override suspend fun fetchTicket(mac: String, challenge: ByteArray): ServerSignedTicket =
        withContext(Dispatchers.IO) { fetch("sdk/ai/device/ticket", mac, challenge, offline = true) }

    override suspend fun fetchOnlineAuth(mac: String, challenge: ByteArray): ServerSignedTicket =
        withContext(Dispatchers.IO) { fetch("sdk/ai/device/auth", mac, challenge, offline = false) }

    private fun fetch(path: String, mac: String, challenge: ByteArray, offline: Boolean): ServerSignedTicket {
        try {
            return fetchWithCredentials(path, mac, challenge, offline)
        } catch (e: HeyCyanServerAuthException) {
            // A stale/refused session credential (a guest JWT lives 24 h) must not be reused: drop it so
            // the next attempt bootstraps again from getGlassesKey.
            if (e.reason == HeyCyanServerAuthException.Reason.TOKEN_REJECTED ||
                e.reason == HeyCyanServerAuthException.Reason.NOT_AUTHORIZED
            ) {
                log("device-auth: dropping the session credential after ${e.reason}")
                session = null
            }
            throw e
        }
    }

    private fun fetchWithCredentials(
        path: String,
        mac: String,
        challenge: ByteArray,
        offline: Boolean,
    ): ServerSignedTicket {
        val current = ensureSession()
        val creds = current.creds
        val normalizedMac = HeyCyanTicketCache.normalize(mac)
        val bodyJson = JSONObject()
            .put("mac", normalizedMac)
            .put("challenge", HeyCyanSignatureCodec.encodeHex(challenge)) // lowercase hex of the glasses' bytes
            .toString()
        val body = bodyJson.toByteArray(Charsets.UTF_8)
        val url = current.baseUrl + path
        val target = "/" + current.baseUrl.toHttpPath() + path
        val signer = HeyCyanRequestSigner(creds.keyId, creds.apiSecret)
        // Guest sessions sign with the guest JWT returned by getGlassesKey; account sessions fall back
        // to the configured account token.
        val headers = signer.headers("POST", target, body, creds.requestToken)
        // Everything a 401 diagnosis needs, in one line (no token material): which host/path was signed,
        // the MAC the server sees, and whether the guest identity travels with the request.
        log(
            "device-auth: url=$url target=$target mac=$mac normalizedMac=$normalizedMac " +
                "challenge=${challenge.size}B guest=${config.isGuest} keyId=${creds.keyId} " +
                "guestId=${creds.guestId.ifBlank { "(none)" }} " +
                "requestToken=${describeToken(creds.requestToken)}",
        )

        val reqBuilder = Request.Builder().url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
        // Guest sessions must name the guest the JWT was issued to; the offline ticket endpoint rejects
        // the request with 401 "Login JWT required" when it is missing.
        if (creds.guestId.isNotBlank()) reqBuilder.addHeader("X-Guest-Id", creds.guestId)
        log("device-auth: headers=${headers.keys.joinToString(",")} xGuestId=${creds.guestId.isNotBlank()}")

        val respBody = http.newCall(reqBuilder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            log("device-auth: $path HTTP ${resp.code} ${describeJson(text)}")
            if (!resp.isSuccessful) {
                throw HeyCyanServerAuthException(
                    reasonForHttp(resp.code), "device-auth $path HTTP ${resp.code} at $url: ${text.take(200)}",
                )
            }
            text
        }
        return parseTicket(normalizedMac, path, respBody, offline)
    }

    private fun parseTicket(mac: String, path: String, json: String, offline: Boolean): ServerSignedTicket {
        val root = runCatching { JSONObject(json) }.getOrElse {
            throw HeyCyanServerAuthException(HeyCyanServerAuthException.Reason.BAD_RESPONSE, "non-JSON response")
        }
        val retCode = root.optInt("retCode", root.optInt("code", 0))
        if (retCode != 0) {
            val reason = if (retCode == 401) HeyCyanServerAuthException.Reason.TOKEN_REJECTED
            else HeyCyanServerAuthException.Reason.SERVER_ERROR
            throw HeyCyanServerAuthException(reason, "device-auth $path retCode=$retCode: ${root.optString("msg")}")
        }
        val data = root.optJSONObject("data")
            ?: throw HeyCyanServerAuthException(HeyCyanServerAuthException.Reason.BAD_RESPONSE, "missing data")

        val sigField = if (offline) "ticketSignature" else "signature"
        val issuedField = if (offline) "ticketIssued" else "issued"
        val expiresField = if (offline) "ticketExpires" else "expires"

        val sigStr = data.optString(sigField).ifBlank { data.optString("signature") }
        val signature = runCatching { HeyCyanSignatureCodec.decodeSignature(sigStr) }.getOrElse {
            throw HeyCyanServerAuthException(HeyCyanServerAuthException.Reason.BAD_RESPONSE, "signature != 256 bytes")
        }
        // The server returns issued/expires in DEVICE-EPOCH seconds. Convert to Unix here
        // (fromServerDeviceEpoch); the frame builder re-applies the offset for the wire.
        val issuedDevice = data.optLong(issuedField).takeIf { it > 0 }
            ?: HeyCyanServerAuthFrames.toDeviceEpoch(System.currentTimeMillis() / 1000)
        val expiresDevice = data.optLong(expiresField).takeIf { it > 0 }
            ?: throw HeyCyanServerAuthException(HeyCyanServerAuthException.Reason.BAD_RESPONSE, "missing expiry")
        val ticket = ServerSignedTicket.fromServerDeviceEpoch(mac, issuedDevice, expiresDevice, signature)
        log(
            "device-auth: ticket mac=${ticket.mac} issued=${ticket.issuedEpoch} " +
                "expires=${ticket.expiresEpoch} signature=${ticket.signature.size}B",
        )
        return ticket
    }

    // ---- getGlassesKey bootstrap -------------------------------------------------------------

    @Synchronized
    private fun ensureSession(): Session {
        session?.let { if (it.creds.isUsable && !it.creds.isExpired()) return it }
        val fresh = provision()
        session = fresh
        return fresh
    }

    /**
     * Bootstraps the signing credential, with the guest fallback the diagnosis asked for: when the build
     * carries an account token and the server refuses it (`TOKEN_REJECTED`), the same call is repeated
     * once without the `token` header so the session degrades to a guest session instead of failing.
     */
    private fun provision(): Session {
        val accountToken = config.accountToken
        if (accountToken.isNotBlank()) {
            try {
                return provision(token = accountToken, withToken = true)
            } catch (e: HeyCyanServerAuthException) {
                if (e.reason != HeyCyanServerAuthException.Reason.TOKEN_REJECTED) throw e
                log("getGlassesKey: the build's account token was rejected (${describeToken(accountToken)})")
                log("getGlassesKey: retrying once as a guest session without the token header")
            }
        }
        return provision(token = "", withToken = false)
    }

    private fun provision(token: String, withToken: Boolean): Session {
        val base = baseFor(withToken)
        val url = base + "encryption/getGlassesKey"
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(keyPair.public.encoded) // X.509 SubjectPublicKeyInfo DER
        val reqJson = JSONObject()
            .put("keyType", "glassesKey")
            .put("publicKey", pubB64)
            .put("type", 1)
            .put("app", config.appId)
            .toString()
        // getGlassesKey is exempt from the v2 signature (POST /encryption/getGlassesKey): an optional
        // account token is the only credential it accepts, and without one it issues a guest session.
        // It returns the per-session signing credential.
        val body = reqJson.toByteArray(Charsets.UTF_8)
        val reqBuilder = Request.Builder().url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        // A guest session sends no token header at all (an empty/unknown one is ignored and answered
        // with a guest JWT, but omitting it is the documented guest path); an account build sends its
        // own token, which makes the server issue an account-bound session.
        if (withToken) reqBuilder.addHeader("token", token)
        val req = reqBuilder.build()
        log("getGlassesKey: url=$url app=${config.appId} guest=${!withToken} token=${describeToken(token)}")
        val text = http.newCall(req).execute().use { resp ->
            val t = resp.body?.string().orEmpty()
            log("getGlassesKey: HTTP ${resp.code} ${describeJson(t)}")
            if (!resp.isSuccessful) {
                throw HeyCyanServerAuthException(
                    reasonForHttp(resp.code), "getGlassesKey HTTP ${resp.code} at $url: ${t.take(200)}",
                )
            }
            t
        }
        val creds = parseGlassesKey(text, keyPair, url)
        log(
            "getGlassesKey: ok keyId=${creds.keyId} guestId=${creds.guestId.ifBlank { "(none)" }} " +
                "requestToken=${describeToken(creds.requestToken)} expiresAtMs=${creds.expiresAtMs}",
        )
        return Session(creds, base)
    }

    private fun parseGlassesKey(json: String, keyPair: KeyPair, url: String): HeyCyanAppCredentials {
        val root = runCatching { JSONObject(json) }.getOrElse {
            throw HeyCyanServerAuthException(HeyCyanServerAuthException.Reason.BAD_RESPONSE, "getGlassesKey non-JSON")
        }
        val retCode = root.optInt("retCode", 0)
        if (retCode != 0) {
            val reason = if (retCode == 401 || retCode == 403) {
                HeyCyanServerAuthException.Reason.TOKEN_REJECTED
            } else {
                HeyCyanServerAuthException.Reason.NOT_AUTHORIZED
            }
            val message = root.optString("message").ifBlank { root.optString("msg") }
            log("getGlassesKey: rejected retCode=$retCode message=$message url=$url")
            throw HeyCyanServerAuthException(reason, "getGlassesKey retCode=$retCode at $url: $message")
        }
        val data = root.optJSONObject("data")
            ?: root.optJSONArray("data")?.optJSONObject(0)
            ?: throw HeyCyanServerAuthException(HeyCyanServerAuthException.Reason.BAD_RESPONSE, "getGlassesKey missing data")
        val signatureVersion = data.optInt("signatureVersion", 0)
        if (signatureVersion != 2) {
            throw HeyCyanServerAuthException(
                HeyCyanServerAuthException.Reason.BAD_RESPONSE,
                "getGlassesKey signatureVersion=$signatureVersion (v2 required)",
            )
        }
        val keyId = data.optString("keyId")
        if (!isUuid(keyId)) {
            throw HeyCyanServerAuthException(
                HeyCyanServerAuthException.Reason.BAD_RESPONSE, "getGlassesKey keyId is not a UUID",
            )
        }
        val encryptedAesKey = data.optString("encryptedAESKey")
        val iv = data.optString("iv")
        val encryptedSigningKey = data.optString("encryptedApiKey")
        if (encryptedAesKey.isBlank() || iv.isBlank() || encryptedSigningKey.isBlank()) {
            throw HeyCyanServerAuthException(
                HeyCyanServerAuthException.Reason.BAD_RESPONSE, "getGlassesKey missing wrapped key fields",
            )
        }
        val aesKey = rsaUnwrapBytes(encryptedAesKey, keyPair)
        val signingKey = aesGcmDecrypt(encryptedSigningKey, aesKey, iv)
        if (signingKey.isBlank()) {
            throw HeyCyanServerAuthException(
                HeyCyanServerAuthException.Reason.BAD_RESPONSE, "getGlassesKey empty signing key",
            )
        }
        val expiresAtSeconds = data.optLong("expiresAt", 0L)
        val expiresAtMs = if (expiresAtSeconds in 1..(Long.MAX_VALUE / 1000)) expiresAtSeconds * 1000 else 0L
        val guestJwt = data.optString("guestJwt")
        return HeyCyanAppCredentials(
            keyId = keyId,
            apiSecret = signingKey,
            accountToken = config.accountToken,
            // Guest sessions must present the server-issued JWT on signed requests; account sessions
            // keep using their account token.
            requestToken = guestJwt.ifBlank { config.accountToken },
            expiresAtMs = expiresAtMs,
            guestId = data.optString("guestId"),
        )
    }

    private fun rsaUnwrapBytes(b64: String, keyPair: KeyPair): ByteArray {
        val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        val spec = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec(oaepMgf1Digest), PSource.PSpecified.DEFAULT)
        cipher.init(Cipher.DECRYPT_MODE, keyPair.private, spec)
        return cipher.doFinal(Base64.getDecoder().decode(b64))
    }

    private fun aesGcmDecrypt(b64Ciphertext: String, aesKey: ByteArray, b64Iv: String): String {
        val iv = Base64.getDecoder().decode(b64Iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(Base64.getDecoder().decode(b64Ciphertext)), Charsets.UTF_8)
    }

    private fun isUuid(value: String): Boolean =
        value.isNotBlank() && runCatching { java.util.UUID.fromString(value) }.isSuccess

    private fun reasonForHttp(code: Int) = when (code) {
        401, 403 -> HeyCyanServerAuthException.Reason.TOKEN_REJECTED
        else -> HeyCyanServerAuthException.Reason.SERVER_ERROR
    }

    /**
     * The base URL a session talks to. A token-less guest session always uses the primary host: the
     * alternate (region) host has no guest path — it answers `getGlassesKey` with `retCode 401
     * "Not logged in yet or token has expired"` (verified live 2026-12-18 against
     * `https://hwapi1.qcwxwire.com/glasses/`).
     */
    private fun baseFor(withToken: Boolean): String =
        (if (withToken) config.baseUrlFor(globalRegion) else config.baseUrl).trimEnd('/') + "/"

    /** Never log a token itself: its length and a six-character prefix are enough to spot a stale one. */
    private fun describeToken(token: String): String =
        if (token.isBlank()) "(none)" else "len=${token.length} head=${token.take(6)}"

    /**
     * A body summary that carries no credential material — `getGlassesKey` bodies contain the guest JWT,
     * so only the return code, the server message and the data field names are reported.
     */
    private fun describeJson(body: String): String {
        val root = runCatching { JSONObject(body) }.getOrNull()
            ?: return "body=${body.replace('\n', ' ').take(120)}"
        val code = root.optInt("retCode", root.optInt("code", 0))
        val message = root.optString("message").ifBlank { root.optString("msg") }
        val data = root.optJSONObject("data")
        val keys = if (data != null) data.keys().asSequence().sorted().joinToString(",") else ""
        return "retCode=$code message=$message data=[$keys]"
    }

    private fun log(message: String) = logger(message)

    private fun String.toHttpPath(): String =
        substringAfter("://").substringAfter('/', "")
}
