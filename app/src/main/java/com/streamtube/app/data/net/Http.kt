package com.streamtube.app.data.net

import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Network options that can change while the app runs. Every client built by [Http] reads
 * them on each new connection, so a change in Settings applies to the next request.
 */
object NetworkOptions {
    @Volatile var ipv4Only: Boolean = false
    @Volatile var proxyType: String = "none" // none | http | socks
    @Volatile var proxyHost: String = ""
    @Volatile var proxyPort: Int = 0
    @Volatile var proxyUser: String = ""
    @Volatile var proxyPassword: String = ""
    /** auto | off | a [DnsProvider]'s key */
    @Volatile var secureDns: String = "auto"

    /** The proxy waits until a video turns out to be blocked in this country. */
    @Volatile private var onlyBlocked: Boolean = false
    /** Such a video is open now. */
    @Volatile private var detour: Boolean = false

    private val ready: Boolean get() = proxyType != "none" && proxyHost.isNotBlank() && proxyPort in 1..65535
    val proxied: Boolean get() = ready && (!onlyBlocked || detour)
    /** Whether there is another way for a video that is blocked here. */
    val canDetour: Boolean get() = ready && onlyBlocked && !detour

    /** Whether the playing video goes through the proxy that is kept for blocked ones. */
    val detoured: Boolean get() = ready && onlyBlocked && detour
    fun detour(on: Boolean) {
        if (detour == on) return
        detour = on
        // Connections made the other way must not be used again.
        if (ready && onlyBlocked) Http.client.connectionPool.evictAll()
    }

    fun use(s: com.streamtube.app.data.prefs.AppSettings) {
        if (secureDns != s.secureDns) Http.dns.reset()
        ipv4Only = s.ipv4Only
        onlyBlocked = s.proxyOnlyBlocked
        proxyType = s.proxyType
        proxyHost = s.proxyHost
        proxyPort = s.proxyPort
        secureDns = s.secureDns
    }
}

private object SettingsProxySelector : ProxySelector() {
    /** With no proxy of its own the app follows the network's, such as one set for the Wi-Fi. */
    private fun system(uri: URI?): List<Proxy> =
        uri?.let { runCatching { getDefault()?.select(it) }.getOrNull() }?.takeIf { it.isNotEmpty() } ?: listOf(Proxy.NO_PROXY)

    override fun select(uri: URI?): List<Proxy> {
        val host = NetworkOptions.proxyHost
        val port = NetworkOptions.proxyPort
        if (!NetworkOptions.proxied) return system(uri)
        val type = when (NetworkOptions.proxyType) {
            "http" -> Proxy.Type.HTTP
            "socks" -> Proxy.Type.SOCKS
            else -> return system(uri)
        }
        return listOf(Proxy(type, InetSocketAddress.createUnresolved(host, port)))
    }

    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
}

object Http {
    const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    @Volatile private var cacheDir: File? = null

    fun init(cacheDir: File) {
        this.cacheDir = cacheDir
        java.net.Authenticator.setDefault(SocksAuthenticator)
    }

    val dns = SettingsDns()

    /** Client for API calls (YouTube, SponsorBlock, DeArrow, RYD). */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(dns)
            .addInterceptor(Untangle(dns))
            .proxySelector(SettingsProxySelector)
            .proxyAuthenticator(ProxyAuthenticator)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .apply { cacheDir?.let { cache(Cache(File(it, "http"), 32L * 1024 * 1024)) } }
            .build()
    }

    /** For the video that plays: a silent connection is given up while there is still something to show. */
    val playClient: OkHttpClient by lazy { client.newBuilder().cache(null).connectTimeout(10, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build() }

    /** Client for media and downloads: same network options, longer timeouts, no cache. */
    val mediaClient: OkHttpClient by lazy {
        client.newBuilder()
            .cache(null)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
