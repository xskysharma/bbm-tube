package com.streamtube.app

import com.streamtube.app.data.account.MemorySecureStore
import com.streamtube.app.data.net.ConnectionTest
import com.streamtube.app.data.net.NetworkOptions
import com.streamtube.app.data.net.ProxyAuthenticator
import com.streamtube.app.data.net.ProxyLogin
import com.streamtube.app.data.net.SettingsDns
import com.streamtube.app.data.net.Untangle
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

@RunWith(RobolectricTestRunner::class)
class NetworkTest {
    private val real = listOf(InetAddress.getByName("142.250.1.1"))
    private val fake = listOf(InetAddress.getByName("203.0.113.9"))
    private var asked = 0
    private val secure = Dns { asked++; real }
    private fun dns(mode: String = "auto", secure: Dns = this.secure, system: (String) -> List<InetAddress>) =
        SettingsDns(Dns { system(it) }, mapOf("cloudflare" to secure), { mode }, { false })

    @After fun reset() { NetworkOptions.proxyType = "none"; NetworkOptions.proxyHost = ""; NetworkOptions.proxyPort = 0; NetworkOptions.proxyUser = ""; NetworkOptions.proxyPassword = "" }

    @Test fun encryptedDnsStepsInOnlyWhenNeeded() {
        assertEquals(fake, dns { fake }.lookup("www.youtube.com"))
        assertEquals("a good answer is used as it is", 0, asked)
        assertEquals(real, dns { throw UnknownHostException(it) }.lookup("www.youtube.com"))
        for (bad in listOf("0.0.0.0", "127.0.0.1", "10.10.34.35", "192.168.1.1")) assertEquals(bad, real, dns { listOf(InetAddress.getByName(bad)) }.lookup("www.youtube.com"))
        assertEquals("always on", real, dns("cloudflare") { fake }.lookup("www.youtube.com"))
        assertTrue("off", runCatching { dns("off") { throw UnknownHostException(it) }.lookup("www.youtube.com") }.exceptionOrNull() is UnknownHostException)
        assertTrue("both fail", runCatching { dns(secure = { throw UnknownHostException(it) }) { throw UnknownHostException(it) }.lookup("www.youtube.com") }.exceptionOrNull() is UnknownHostException)
        val before = asked
        for (local in listOf("router", "nas.local", "192.168.1.4")) runCatching { dns { throw UnknownHostException(it) }.lookup(local) }
        assertEquals("names at home stay at home", before, asked)
    }

    @Test fun aFakeSiteIsLeftForTheRealOne() {
        val dns = dns { fake }
        var tries = 0
        fun client(alwaysFails: Boolean = false) = OkHttpClient.Builder().addInterceptor(Untangle(dns)).addInterceptor { chain ->
            tries++
            if (alwaysFails || dns.lookup(chain.request().url.host) == fake) throw SSLHandshakeException("not YouTube's certificate")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body("ok".toResponseBody()).build()
        }.build()
        fun get(url: String, c: OkHttpClient = client()) = runCatching { c.newCall(Request.Builder().url(url).build()).execute().use { it.code } }
        assertEquals(200, get("https://www.youtube.com/").getOrNull())
        assertEquals(2, tries)
        assertEquals("the next request goes right at once", 200, get("https://www.youtube.com/").getOrNull())
        assertEquals(3, tries)
        assertTrue("a wrong certificate is never accepted", get("https://i.ytimg.com/", client(alwaysFails = true)).isFailure)
        assertTrue("other sites aren't retried", get("https://example.com/").isFailure)
        NetworkOptions.proxyType = "http"; NetworkOptions.proxyHost = "proxy.example"; NetworkOptions.proxyPort = 8080
        assertTrue("with a proxy the proxy does the lookups", get("https://m.youtube.com/").isFailure)
    }

    @Test fun theProxyLoginIsKeptAndSentOnce() {
        val store = MemorySecureStore()
        ProxyLogin(store).set("me", "p@ss:word")
        NetworkOptions.proxyUser = ""
        assertEquals("p@ss:word", ProxyLogin(store).password)
        val asked = Response.Builder().request(Request.Builder().url("https://www.youtube.com/").build()).protocol(Protocol.HTTP_1_1).code(407).message("").build()
        val again = ProxyAuthenticator.authenticate(null, asked)!!
        assertTrue(again.header("Proxy-Authorization")!!.startsWith("Basic "))
        assertNull(ProxyAuthenticator.authenticate(null, asked.newBuilder().request(again).build()))
        ProxyLogin(store).set("", "")
        assertNull(store.read())
    }

    @Test fun theConnectionTestSaysWhatHelps() {
        fun report(up: Boolean, network: Boolean, secure: Boolean, proxied: Boolean = false) = ConnectionTest.Report(ConnectionTest.Part.entries.associateWith { up }, network, secure, proxied)
        assertEquals("Everything works.", report(true, true, true).advice)
        assertTrue(report(true, false, true).advice.contains("encrypted DNS"))
        assertTrue(report(false, true, true).advice.contains("VPN"))
        assertTrue(report(false, true, true, proxied = true).advice.contains("proxy"))
        assertFalse(report(false, true, true).allWell)
    }
}
