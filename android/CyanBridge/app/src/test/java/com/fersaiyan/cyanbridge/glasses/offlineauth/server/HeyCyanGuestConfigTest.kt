package com.fersaiyan.cyanbridge.glasses.offlineauth.server

import com.fersaiyan.cyanbridge.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The config this build ships: the vendor's public global endpoints and app id are the defaults, so a
 * stock build starts a **guest** session (no token header on getGlassesKey, a `guestJwt` in reply). A
 * build that supplies `HEYCYAN_AUTH_TOKEN` becomes an account session instead. No per-install token is
 * minted any more: the server ignores an unrecognised one, so a guest session simply sends none.
 */
@RunWith(RobolectricTestRunner::class)
class HeyCyanGuestConfigTest {

    @Test
    fun deviceTokenIsTheBakedAccountTokenOrBlankForAGuestSession() {
        val baked = BuildConfig.HEYCYAN_AUTH_TOKEN.trim()
        assertEquals(baked, HeyCyanServerAuthConfigProvider.deviceToken())
    }

    @Test
    fun fromBuildConfigFallsBackToTheGuestEndpoints() {
        val config = HeyCyanServerAuthConfigProvider.fromBuildConfig()
        if (BuildConfig.HEYCYAN_AUTH_BASE_URL.isBlank()) {
            assertEquals(HeyCyanServerAuthConfig.GUEST_BASE_URL, config.baseUrl)
        } else {
            assertEquals(BuildConfig.HEYCYAN_AUTH_BASE_URL, config.baseUrl)
        }
        if (BuildConfig.HEYCYAN_AUTH_APP_ID.isBlank()) {
            assertEquals(HeyCyanServerAuthConfig.GUEST_APP_ID, config.appId)
        }
        if (BuildConfig.HEYCYAN_AUTH_ALT_BASE_URL.isBlank()) {
            assertEquals(HeyCyanServerAuthConfig.GUEST_ALT_BASE_URL, config.altBaseUrl)
        }
        // A guest session is provisioned: a blank token only selects the token-less bootstrap.
        assertTrue("the guest defaults provision the path", config.isProvisioned)
        assertEquals(BuildConfig.HEYCYAN_AUTH_TOKEN.isBlank(), config.isGuest)
        assertEquals(config.isGuest, config.accountToken.isBlank())
        assertTrue("the path is active by default", HeyCyanServerAuthConfigProvider.isActive())
    }

    @Test
    fun theGuestDefaultsNameTheVendorGlobalEndpoints() {
        val guest = HeyCyanServerAuthConfig.GUEST
        assertEquals("https://hw.qlifesnap.com/future/", guest.baseUrl)
        assertEquals("https://hwapi1.qcwxwire.com/glasses/", guest.altBaseUrl)
        assertEquals("PrismPro", guest.appId)
        assertTrue(guest.isGuest)
        assertTrue(guest.isProvisioned)
        // Region selection: a global account uses the alt host when one is configured.
        assertEquals(guest.altBaseUrl, guest.baseUrlFor(global = true))
        assertEquals(guest.baseUrl, guest.baseUrlFor(global = false))
    }
}
