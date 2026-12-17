package com.fersaiyan.cyanbridge.glasses.offlineauth.server

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * The shipped build's guest session, end to end against a scripted server (no network):
 *
 *  - `encryption/getGlassesKey` is called **without** a `token` header (blank account token), with the
 *    configured app id, and its `guestJwt` / `guestId` / wrapped signing key are unwrapped as the live
 *    server does (RSA-OAEP SHA-256 with MGF1-SHA-1 into a 32-byte AES key, then AES-GCM).
 *  - the signed `sdk/ai/device/ticket` request presents `token: <guestJwt>` **and** `X-Guest-Id:
 *    <guestId>` — the two headers the live endpoint requires (without `X-Guest-Id` it answers
 *    401 "Login JWT required").
 *  - a 200 ticket reply parses into a [ServerSignedTicket] whose window is converted from device epoch.
 */
@RunWith(RobolectricTestRunner::class)
class HeyCyanServerAuthClientGuestTest {

    /** Guest session: endpoints and app id known, no account token. */
    private val guestConfig = HeyCyanServerAuthConfig(
        baseUrl = "https://example.invalid/future/",
        altBaseUrl = "",
        appId = "PrismPro",
        accountToken = "",
    )

    private val keyId = "8b0f6a68-6d7c-4f2b-9f6e-2d1a3c4b5e6f"
    private val signingKey = "2cp1Yz9vQk3sT8mXwR4nJ7hL0bG5dF6aE1uI2oP3qS4"
    private val guestId = "g_92f7f2c1ca9e893fba339bfcfb4244a3"
    private val guestJwt = "eyJ0eXAiOiJKV1Qi.eyJhdWQiOiJxYy1ndWVzdCJ9.signature"

    @Test
    fun guestSessionOmitsTheTokenHeaderAndSendsTheGuestId() = runBlocking {
        var glassesKeyRequest: Request? = null
        var glassesKeyBody = ByteArray(0)
        var ticketRequest: Request? = null
        var ticketBody = ByteArray(0)
        var calls = 0
        val nowDevice = System.currentTimeMillis() / 1000 - HeyCyanServerAuthFrames.DEVICE_EPOCH_OFFSET_SECONDS

        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val req = chain.request()
            val body = Buffer().also { req.body!!.writeTo(it) }.readByteArray()
            calls++
            when {
                req.url.encodedPath.endsWith("/encryption/getGlassesKey") -> {
                    glassesKeyRequest = req
                    glassesKeyBody = body
                    val pubB64 = JSONObject(String(body)).getString("publicKey")
                    val pub = KeyFactory.getInstance("RSA")
                        .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(pubB64)))
                    val aesKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
                    val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
                    val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
                    rsa.init(
                        Cipher.ENCRYPT_MODE, pub,
                        OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec("SHA-1"), PSource.PSpecified.DEFAULT),
                    )
                    val wrappedAes = Base64.getEncoder().encodeToString(rsa.doFinal(aesKey))
                    val aes = Cipher.getInstance("AES/GCM/NoPadding")
                    aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
                    val wrappedSigningKey = Base64.getEncoder()
                        .encodeToString(aes.doFinal(signingKey.toByteArray(Charsets.UTF_8)))
                    val reply = JSONObject()
                        .put("retCode", 0)
                        .put(
                            "data", JSONObject()
                                .put("keyId", keyId)
                                .put("signatureVersion", 2)
                                .put("encryptedAESKey", wrappedAes)
                                .put("iv", Base64.getEncoder().encodeToString(iv))
                                .put("encryptedApiKey", wrappedSigningKey)
                                .put("expiresAt", System.currentTimeMillis() / 1000 + 86_400)
                                .put("guestId", guestId)
                                .put("guestJwt", guestJwt),
                        )
                    ok(req, reply.toString())
                }
                else -> {
                    ticketRequest = req
                    ticketBody = body
                    val sig = ByteArray(256).also { SecureRandom().nextBytes(it) }
                    val reply = JSONObject()
                        .put("retCode", 0)
                        .put(
                            "data", JSONObject()
                                .put("ticketIssued", nowDevice)
                                .put("ticketExpires", nowDevice + 172_800)
                                .put("ticketSignature", Base64.getEncoder().encodeToString(sig)),
                        )
                    ok(req, reply.toString())
                }
            }
        }).build()

        val ticket = HeyCyanServerAuthClient(guestConfig, http = http)
            .fetchTicket("D4:9E:3F:25:7A:01", ByteArray(16))

        // 1) bootstrap: no token header at all on a guest session
        assertEquals("/future/encryption/getGlassesKey", glassesKeyRequest!!.url.encodedPath)
        assertNull("a guest session sends no token header", glassesKeyRequest!!.header("token"))
        assertEquals("PrismPro", JSONObject(String(glassesKeyBody)).getString("app"))

        // 2) signed ticket request: guest JWT as token, guest id in X-Guest-Id, signature over the body
        val signed = ticketRequest!!
        assertEquals("/future/sdk/ai/device/ticket", signed.url.encodedPath)
        assertEquals(guestJwt, signed.header("token"))
        assertEquals(guestId, signed.header("X-Guest-Id"))
        assertEquals(keyId, signed.header("X-Key-Id"))
        assertEquals("2", signed.header("X-Signature-Version"))
        val expected = HeyCyanRequestSigner(keyId, signingKey).sign(
            "POST", "/future/sdk/ai/device/ticket", ticketBody,
            signed.header("X-Nonce")!!, signed.header("X-Timestamp")!!,
        )
        assertEquals(expected, signed.header("X-Signature"))

        // 3) the parsed ticket: normalized MAC, 48 h window in Unix seconds
        assertEquals("D49E3F257A01", ticket.mac)
        assertEquals(nowDevice + HeyCyanServerAuthFrames.DEVICE_EPOCH_OFFSET_SECONDS, ticket.issuedEpoch)
        assertEquals(ticket.issuedEpoch + 172_800, ticket.expiresEpoch)
        assertEquals(256, ticket.signature.size)
        assertTrue(ticket.isValidAt(ticket.issuedEpoch + 60))
        assertEquals(2, calls)
    }

    @Test
    fun guestConfigIsProvisionedWithoutAToken() {
        assertTrue(guestConfig.isProvisioned)
        assertTrue(guestConfig.isGuest)
        assertTrue(HeyCyanServerAuthConfig.GUEST.isProvisioned)
    }

    private fun ok(req: Request, body: String): Response =
        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/json".toMediaType())).build()
}
