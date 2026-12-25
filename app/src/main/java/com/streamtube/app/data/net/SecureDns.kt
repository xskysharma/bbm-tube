package com.streamtube.app.data.net

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/** The encrypted (DNS over HTTPS) resolvers on offer, reached by address so that they need no DNS themselves. */
enum class DnsProvider(val key: String, val label: String, private val url: String, private vararg val at: String) {
    Cloudflare("cloudflare", "Cloudflare", "https://cloudflare-dns.com/dns-query", "1.1.1.1", "1.0.0.1", "2606:4700:4700::1111"),
    Google("google", "Google", "https://dns.google/dns-query", "8.8.8.8", "8.8.4.4", "2001:4860:4860::8888"),
    Dns4Eu("dns4eu", "DNS4EU Protective", "https://protective.joindns4.eu/dns-query", "86.54.11.1", "86.54.11.201", "2a13:1001::86:54:11:1"),
    Quad9("quad9", "Quad9", "https://dns.quad9.net/dns-query", "9.9.9.9", "149.112.112.112", "2620:fe::fe");

    val dns: Dns by lazy {
        val client = OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build()
        DnsOverHttps.Builder().client(client).url(url.toHttpUrl()).bootstrapDnsHosts(at.map(InetAddress::getByName)).build()
    }
}

/**
 * Looks names up. In "auto" the network's own DNS is asked first, and encrypted DNS takes over when
 * that gives no answer, an address that can't be right, or one that turned out not to be the real site
 * (see [Untangle]). A provider's key asks only that provider; "off" asks only the network.
 */
class SettingsDns(
    private val system: Dns = Dns.SYSTEM,
    private val providers: Map<String, Dns> = DnsProvider.entries.associate { it.key to Dns { host -> it.dns.lookup(host) } },
    private val mode: () -> String = { NetworkOptions.secureDns },
    private val ipv4Only: () -> Boolean = { NetworkOptions.ipv4Only },
) : Dns {
    private val distrusted = ConcurrentHashMap.newKeySet<String>()
    private class Known(val addresses: List<InetAddress>, val until: Long)
    private val known = ConcurrentHashMap<String, Known>()

    override fun lookup(hostname: String): List<InetAddress> {
        val all = find(hostname)
        if (!ipv4Only()) return all
        return all.filterIsInstance<Inet4Address>().ifEmpty { all }
    }

    private fun find(host: String): List<InetAddress> {
        val mode = mode()
        if (mode == "off" || !isPublicName(host)) return system.lookup(host)
        providers[mode]?.let { return encrypted(host, listOf(it)) }
        if (host in distrusted) runCatching { return encrypted(host) }
        val answer = runCatching { system.lookup(host) }
        answer.getOrNull()?.let { found -> if (found.isNotEmpty() && found.none(::isBogus)) return found }
        return runCatching { encrypted(host) }.getOrElse { throw (answer.exceptionOrNull() ?: UnknownHostException("$host: the network gives a wrong address")) }
    }

    private fun encrypted(host: String, from: Collection<Dns> = providers.filterKeys { it != "dns4eu" }.values): List<InetAddress> {
        known[host]?.let { if (it.until > System.nanoTime()) return it.addresses }
        var last: Exception? = null
        for (dns in from) try {
            val found = dns.lookup(host)
            if (found.isEmpty()) continue
            if (known.size > 500) known.clear()
            known[host] = Known(found, System.nanoTime() + TimeUnit.MINUTES.toNanos(5))
            return found
        } catch (e: Exception) { last = e }
        throw UnknownHostException(host).apply { last?.let(::initCause) }
    }

    /** From now on the network's answer for [host] isn't used. False when that changes nothing. */
    fun distrust(host: String): Boolean = mode() == "auto" && isPublicName(host) && distrusted.add(host)

    /** After a change of network or settings. */
    fun reset() { distrusted.clear(); known.clear() }

    companion object {
        private val ADDRESS = Regex("[0-9.]+|.*:.*")
        internal fun isPublicName(host: String) = '.' in host && !ADDRESS.matches(host) && !host.endsWith(".local") && !host.endsWith(".lan") && !host.endsWith(".home.arpa")
        /** No public site lives at these; blocking resolvers answer with them. */
        internal fun isBogus(a: InetAddress) = a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress
    }
}

/**
 * When YouTube can't be reached, or something without its certificate answers in its place, the
 * network's DNS may have sent the app to the wrong server: encrypted DNS is asked and the request
 * is made once more. The certificate is checked just the same on the second try.
 */
class Untangle(private val dns: SettingsDns) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        return try {
            chain.proceed(request)
        } catch (e: IOException) {
            val misled = e is SSLException || e is ConnectException || e is SocketTimeoutException && e.message.orEmpty().contains("connect", ignoreCase = true)
            if (!misled || chain.call().isCanceled() || request.body?.isOneShot() == true || !isYouTube(request.url.host) || NetworkOptions.proxied || !dns.distrust(request.url.host)) throw e
            chain.proceed(request)
        }
    }

    companion object {
        private val SITES = listOf("youtube.com", "youtu.be", "googlevideo.com", "ytimg.com", "ggpht.com", "youtubei.googleapis.com", "youtube-nocookie.com")
        internal fun isYouTube(host: String) = SITES.any { host == it || host.endsWith(".$it") }
    }
}
