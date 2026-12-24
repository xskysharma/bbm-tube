package com.streamtube.app.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import okhttp3.Dns
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Tries what the app needs from the network and says in plain words what is in the way. */
object ConnectionTest {
    enum class Part(val label: String, val url: String) {
        Site("YouTube", "https://www.youtube.com/generate_204"),
        Pictures("Pictures", "https://i.ytimg.com/generate_204"),
        Video("Video servers", "https://redirector.googlevideo.com/generate_204"),
    }

    data class Report(val reached: Map<Part, Boolean>, val networkDns: Boolean, val secureDns: Boolean, val proxied: Boolean) {
        val allWell get() = reached.values.all { it }
        val advice: String get() = when {
            allWell && !proxied && !networkDns -> "Everything works. This network hides YouTube's address, and encrypted DNS gets past that."
            allWell -> "Everything works" + if (proxied) " through your proxy." else "."
            proxied && reached.values.none { it } -> "Your proxy doesn't answer, or refuses the user name or password. Check it, or turn the proxy off. While it is on, the app never goes around it."
            reached.values.none { it } && !networkDns && !secureDns -> "Nothing answers. Check the internet connection first. If other sites work, this network blocks YouTube, and a VPN or proxy is needed."
            reached.values.none { it } -> "This network blocks YouTube's servers, not only their names. Encrypted DNS can't help with that: use a VPN app, or set up a proxy or Orbot here."
            else -> "This network blocks part of YouTube (" + reached.filterValues { !it }.keys.joinToString { it.label.lowercase() } + "). A VPN app or a proxy gets past that."
        }
    }

    suspend fun run(): Report = coroutineScope {
        val client = Http.client.newBuilder().cache(null).connectTimeout(8, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS).build()
        val parts = Part.entries.map { p ->
            async(Dispatchers.IO) { p to runCatching { runInterruptible { client.newCall(Request.Builder().url(p.url).build()).execute().use { it.code < 500 } } }.getOrDefault(false) }
        }
        fun names(dns: Dns) = async(Dispatchers.IO) { runCatching { dns.lookup("www.youtube.com").let { a -> a.isNotEmpty() && a.none(SettingsDns::isBogus) } }.getOrDefault(false) }
        val network = names(Dns.SYSTEM)
        val secure = names { host -> DnsProvider.entries.firstNotNullOfOrNull { p -> runCatching { p.dns.lookup(host) }.getOrNull() }.orEmpty() }
        Report(parts.awaitAll().toMap(), network.await(), secure.await(), NetworkOptions.proxied)
    }
}
