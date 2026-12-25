package com.streamtube.app

import com.streamtube.app.data.net.NetworkOptions
import com.streamtube.app.data.prefs.AppSettings
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The proxy that is kept for videos blocked in this country. */
@RunWith(RobolectricTestRunner::class)
class BlockedRouteTest {
    private val proxy = AppSettings(proxyType = "socks", proxyHost = "127.0.0.1", proxyPort = 9050)

    @After fun back() { NetworkOptions.detour(false); NetworkOptions.use(AppSettings()) }

    @Test fun usualProxyTakesEverything() {
        NetworkOptions.use(proxy)
        assertTrue(NetworkOptions.proxied); assertFalse(NetworkOptions.canDetour)
    }

    @Test fun onlyABlockedVideoGoesThroughIt() {
        NetworkOptions.use(proxy.copy(proxyOnlyBlocked = true))
        assertFalse(NetworkOptions.proxied); assertTrue(NetworkOptions.canDetour)
        NetworkOptions.detour(true)
        assertTrue(NetworkOptions.proxied); assertFalse("it is tried once", NetworkOptions.canDetour)
        NetworkOptions.detour(false)
        assertFalse(NetworkOptions.proxied)
    }

    @Test fun withoutAProxyThereIsNoOtherWay() {
        NetworkOptions.use(AppSettings(proxyOnlyBlocked = true))
        assertFalse(NetworkOptions.canDetour)
    }
}
