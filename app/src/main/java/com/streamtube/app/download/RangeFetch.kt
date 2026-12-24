package com.streamtube.app.download

import com.streamtube.app.data.net.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Downloads a file of known length over several connections, in ranges: YouTube slows down
 * or cuts off long single requests. A range that fails is asked for again from where it stopped,
 * and a paused file goes on with the ranges it still lacks: those it has are listed in a file beside it.
 */
object RangeFetch {
    const val CONNECTIONS = 4
    const val CHUNK = 8L * 1024 * 1024
    private const val TRIES = 4

    suspend fun fetch(
        client: OkHttpClient, url: String, length: Long, out: File,
        connections: Int = CONNECTIONS, chunk: Long = CHUNK, onProgress: suspend (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        require(length > 0)
        val list = File(out.path + ".parts")
        val chunks = ((length + chunk - 1) / chunk).toInt()
        val header = "$length $chunk"
        val lines = if (list.exists() && out.length() == length) list.readLines() else emptyList()
        val have = if (lines.firstOrNull() == header) lines.drop(1).mapNotNull { it.toIntOrNull() }.filter { it in 0 until chunks }.toSet() else emptySet()
        if (have.isEmpty()) list.writeText(header + "\n")
        RandomAccessFile(out, "rw").use { it.setLength(length) }
        val next = AtomicInteger()
        val done = AtomicLong(have.sumOf { minOf(chunk, length - it * chunk) })
        if (have.isNotEmpty()) onProgress(done.get())
        coroutineScope {
            List(minOf(connections, chunks)) {
                async {
                    while (true) {
                        val i = next.getAndIncrement()
                        if (i >= chunks) break
                        if (i in have) continue
                        val start = i * chunk
                        range(client, url, start, minOf(start + chunk, length), out) { onProgress(done.addAndGet(it)) }
                        synchronized(list) { list.appendText("$i\n") }
                    }
                }
            }.awaitAll()
        }
        Unit
    }

    private suspend fun range(client: OkHttpClient, url: String, start: Long, end: Long, out: File, got: suspend (Long) -> Unit) = withContext(Dispatchers.IO) {
        var pos = start
        var failures = 0
        RandomAccessFile(out, "rw").use { file ->
            file.seek(pos)
            val buf = ByteArray(64 * 1024)
            while (pos < end) {
                val before = pos
                try {
                    val request = Request.Builder().url(url).header("Range", "bytes=$pos-${end - 1}").header("User-Agent", Http.BROWSER_UA).build()
                    client.newCall(request).execute().use { r ->
                        if (!r.isSuccessful) throw Refused(r.code)
                        // A server that ignores the range sends the file from its start: only right for the start.
                        if (r.code != 206 && pos != 0L) throw IOException("The server can't send parts of this file")
                        r.body.byteStream().use { input ->
                            while (pos < end) {
                                ensureActive()
                                val n = input.read(buf, 0, minOf(buf.size.toLong(), end - pos).toInt())
                                if (n < 0) break
                                file.write(buf, 0, n)
                                pos += n
                                got(n.toLong())
                            }
                        }
                    }
                    if (pos < end && pos == before) throw IOException("The download stopped before it was complete")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    // A link that has expired or is refused won't get better by asking again.
                    if (e is Refused && e.code in 400..499 && e.code != 429) throw e
                    failures = if (pos > before) 1 else failures + 1
                    if (failures >= TRIES) throw e
                    delay(500L shl failures)
                }
            }
        }
    }

    private class Refused(val code: Int) : IOException("Server answered HTTP $code")
}
