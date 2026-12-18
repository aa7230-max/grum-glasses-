package com.fersaiyan.cyanbridge.glasses.offlineauth.server

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 1.0.7 diagnosis of the on-device `server-error:TOKEN_REJECTED`:
 *
 *  - **Host**: a guest session must use the primary base URL. The alternate (region) host
 *    `hwapi1.qcwxwire.com/glasses/` has no guest path — live on 2026-12-18 it answered even
 *    `getGlassesKey` with `retCode 401 "Not logged in yet or token has expired"`. The client used to
 *    resolve the alt host for every session (globalRegion default), which is what the device saw.
 *  - **Fallback**: a build whose account token the server refuses retries the bootstrap once without the
 *    `token` header, i.e. as a guest session on the primary host, instead of failing the unlock.
 *  - **Diagnosis**: the exception message carries the URL, the HTTP code and the response body so the
 *    logcat step line can name them.
 */
@RunWith(RobolectricTestRunner::class)
class HeyCyanServerAuthGuestFallbackTest {

    private val primary = "https://primary.invalid/future/"
    private val alt = "https://alt.invalid/glasses/"

    private fun rejecting(name: String, statusStart: Int = 401): OkHttpClient =
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(statusStart).message(name)
                .body(
                    """{"retCode":$statusStart,"message":"$name"}"""
                        .toResponseBody("application/json".toMediaType()),
                ).build()
        }).build()

    /** Records every request the client makes and answers all of them with a 401 body. */
    private class Recorder : Interceptor {
        val requests = mutableListOf<Request>()
        override fun intercept(chain: Interceptor.Chain): Response {
            requests += chain.request()
            return Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(401).message("unauthorized")
                .body(
                    """{"retCode":401,"message":"Not logged in yet or token has expired"}"""
                        .toResponseBody("application/json".toMediaType()),
                ).build()
        }
    }

    @Test
    fun aGuestSessionUsesThePrimaryHostEvenWhenAnAltHostIsConfigured() = runBlocking {
        val recorder = Recorder()
        val http = OkHttpClient.Builder().addInterceptor(recorder).build()
        val config = HeyCyanServerAuthConfig(
            baseUrl = primary, altBaseUrl = alt, appId = "PrismPro", accountToken = "",
        )
        assertTrue(config.isGuest)

        val failure = runCatching {
            HeyCyanServerAuthClient(config, http = http).fetchTicket("D49E3F257A01", ByteArray(16))
        }.exceptionOrNull()

        assertTrue("the 401 stops the flow", failure is HeyCyanServerAuthException)
        assertEquals(1, recorder.requests.size)
        val first = recorder.requests.first()
        assertEquals("primary.invalid", first.url.host)
        assertEquals("/future/encryption/getGlassesKey", first.url.encodedPath)
        assertNull("a guest bootstrap sends no token header", first.header("token"))
    }

    @Test
    fun anAccountSessionKeepsResolvingTheRegionHost() = runBlocking {
        val recorder = Recorder()
        val http = OkHttpClient.Builder().addInterceptor(recorder).build()
        val config = HeyCyanServerAuthConfig(
            baseUrl = primary, altBaseUrl = alt, appId = "PrismPro", accountToken = "account-token",
        )

        runCatching { HeyCyanServerAuthClient(config, http = http).fetchTicket("D49E3F257A01", ByteArray(16)) }

        assertEquals("alt.invalid", recorder.requests.first().url.host)
        assertEquals("account-token", recorder.requests.first().header("token"))
    }

    @Test
    fun aRejectedAccountTokenFallsBackToATokenLessGuestBootstrap() = runBlocking {
        val recorder = Recorder()
        val http = OkHttpClient.Builder().addInterceptor(recorder).build()
        val config = HeyCyanServerAuthConfig(
            baseUrl = primary, altBaseUrl = alt, appId = "PrismPro", accountToken = "stale-build-token",
        )

        val failure = runCatching {
            HeyCyanServerAuthClient(config, http = http).fetchTicket("D49E3F257A01", ByteArray(16))
        }.exceptionOrNull()

        assertTrue(failure is HeyCyanServerAuthException)
        assertEquals(HeyCyanServerAuthException.Reason.TOKEN_REJECTED, (failure as HeyCyanServerAuthException).reason)
        assertEquals("the bootstrap is retried once, as a guest", 2, recorder.requests.size)

        val accountTry = recorder.requests[0]
        assertEquals("alt.invalid", accountTry.url.host)
        assertEquals("stale-build-token", accountTry.header("token"))

        val guestTry = recorder.requests[1]
        assertEquals("the guest retry moves to the primary host", "primary.invalid", guestTry.url.host)
        assertEquals("/future/encryption/getGlassesKey", guestTry.url.encodedPath)
        assertNull(guestTry.header("token"))
    }

    @Test
    fun theServerErrorNamesTheHostTheCodeAndTheBody() = runBlocking {
        val http = rejecting("Not logged in yet or token has expired")
        val config = HeyCyanServerAuthConfig(
            baseUrl = primary, altBaseUrl = alt, appId = "PrismPro", accountToken = "",
        )

        val failure = runCatching {
            HeyCyanServerAuthClient(config, http = http).fetchTicket("D49E3F257A01", ByteArray(16))
        }.exceptionOrNull() as HeyCyanServerAuthException

        val message = failure.message.orEmpty()
        assertTrue("keeps the URL: $message", message.contains("https://primary.invalid/future/encryption/getGlassesKey"))
        assertTrue("keeps the HTTP code: $message", message.contains("HTTP 401"))
        assertTrue("keeps the server's own message: $message", message.contains("Not logged in yet or token has expired"))
    }

    @Test
    fun theDeviceAuthErrorNamesTheTicketEndpoint() = runBlocking {
        // getGlassesKey succeeds against a scripted envelope, then the ticket endpoint answers 401: the
        // step line must say which of the two endpoints refused the request.
        val config = HeyCyanServerAuthConfig(
            baseUrl = primary, altBaseUrl = "", appId = "PrismPro", accountToken = "",
        )
        val client = HeyCyanServerAuthClient(
            config,
            http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val code = if (req.url.encodedPath.endsWith("getGlassesKey")) 200 else 401
                val body = if (code == 200) glassesKeyEnvelope(req) else
                    """{"retCode":401,"message":"Login JWT required for this endpoint"}"""
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("x")
                    .body(body.toResponseBody("application/json".toMediaType())).build()
            }).build(),
        )

        val failure = runCatching { client.fetchTicket("D49E3F257A01", ByteArray(16)) }
            .exceptionOrNull() as HeyCyanServerAuthException

        assertEquals(HeyCyanServerAuthException.Reason.TOKEN_REJECTED, failure.reason)
        val message = failure.message.orEmpty()
        assertTrue("names the ticket endpoint: $message", message.contains("sdk/ai/device/ticket"))
        assertTrue("keeps the URL: $message", message.contains("https://primary.invalid/future/sdk/ai/device/ticket"))
        assertTrue("keeps the body: $message", message.contains("Login JWT required"))
    }

    // ---- scripted getGlassesKey envelope (mirrors the live reply, guest session) ---------------

    private fun glassesKeyEnvelope(req: Request): String {
        val publicKey = org.json.JSONObject(
            okio.Buffer().also { req.body!!.writeTo(it) }.readUtf8(),
        ).getString("publicKey")
        val key = java.security.KeyFactory.getInstance("RSA")
            .generatePublic(java.security.spec.X509EncodedKeySpec(java.util.Base64.getDecoder().decode(publicKey)))
        val aesKey = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val rsa = javax.crypto.Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsa.init(
            javax.crypto.Cipher.ENCRYPT_MODE, key,
            javax.crypto.spec.OAEPParameterSpec(
                "SHA-256", "MGF1", java.security.spec.MGF1ParameterSpec("SHA-1"),
                javax.crypto.spec.PSource.PSpecified.DEFAULT,
            ),
        )
        val wrappedAes = java.util.Base64.getEncoder().encodeToString(rsa.doFinal(aesKey))
        val aes = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(aesKey, "AES"),
            javax.crypto.spec.GCMParameterSpec(128, iv),
        )
        val wrappedKey = java.util.Base64.getEncoder()
            .encodeToString(aes.doFinal("2cp1Yz9vQk3sT8mXwR4nJ7hL0bG5dF6aE1uI2oP3qS4".toByteArray()))
        return org.json.JSONObject()
            .put("retCode", 0)
            .put(
                "data", org.json.JSONObject()
                    .put("keyId", "8b0f6a68-6d7c-4f2b-9f6e-2d1a3c4b5e6f")
                    .put("signatureVersion", 2)
                    .put("encryptedAESKey", wrappedAes)
                    .put("iv", java.util.Base64.getEncoder().encodeToString(iv))
                    .put("encryptedApiKey", wrappedKey)
                    .put("expiresAt", System.currentTimeMillis() / 1000 + 3600)
                    .put("guestJwt", "eyJ0eXAiOiJKV1Qi.eyJhdWQiOiJxYy1ndWVzdCJ9.signature")
                    .put("guestId", "g_92f7f2c1ca9e893fba339bfcfb4244a3"),
            )
            .toString()
    }
}
