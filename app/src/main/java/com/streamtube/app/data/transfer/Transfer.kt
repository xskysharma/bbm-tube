package com.streamtube.app.data.transfer

import com.streamtube.app.data.backup.SubscriptionFormats
import com.streamtube.app.data.db.Subscription
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Semaphore
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * Moves subscriptions between two devices on the same network, without an account or a server.
 *
 * One device shows a code: its address on the network and a key made for this once. The other one scans
 * or types it, connects, and both sides encrypt everything with that key (AES-256-GCM), so nobody else
 * on the network can read or change it. Channels are only ever added. The desktop app speaks the same:
 * desktop/src/transfer.rs.
 */

/** What the QR code holds: 4 bytes of address, 2 of port and 10 of key, as 26 letters that can also be typed. */
class TransferCode(val address: InetAddress, val port: Int, val key: ByteArray) {
    val text: String get() = Base32.encode(address.address + byteArrayOf((port shr 8).toByte(), port.toByte()) + key)
    val link: String get() = LINK + text

    /** In groups, for reading it out or typing it. */
    val typed: String get() = text.chunked(4).joinToString(" ")

    companion object {
        const val LINK = "streamtube://pair/"
        const val KEY_BYTES = 10

        fun new(address: InetAddress, port: Int) = TransferCode(address, port, ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) })

        /** Reads a scanned link or typed letters; null when it is something else, or points outside the home network. */
        fun read(text: String, allowLoopback: Boolean = false): TransferCode? {
            val t = text.trim()
            if ("://" in t && !t.startsWith(LINK, ignoreCase = true)) return null
            val b = Base32.decode(t.drop(if (t.startsWith(LINK, ignoreCase = true)) LINK.length else 0)) ?: return null
            if (b.size != 6 + KEY_BYTES) return null
            val address = InetAddress.getByAddress(b.copyOfRange(0, 4))
            val port = ((b[4].toInt() and 255) shl 8) or (b[5].toInt() and 255)
            val home = address.isSiteLocalAddress || address.isLinkLocalAddress || (allowLoopback && address.isLoopbackAddress)
            return if (home && port >= 1024) TransferCode(address, port, b.copyOfRange(6, b.size)) else null
        }
    }
}

/** Letters that can't be mistaken for each other: no I, L, O or U. */
internal object Base32 {
    private const val LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun encode(b: ByteArray): String = buildString {
        var held = 0; var bits = 0
        for (x in b) {
            held = (held shl 8) or (x.toInt() and 255); bits += 8
            while (bits >= 5) { append(LETTERS[(held shr (bits - 5)) and 31]); bits -= 5 }
            held = held and ((1 shl bits) - 1)
        }
        if (bits > 0) append(LETTERS[(held shl (5 - bits)) and 31])
    }

    fun decode(text: String): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        var held = 0; var bits = 0
        for (ch in text.uppercase()) {
            if (ch == ' ' || ch == '-') continue
            val v = LETTERS.indexOf(when (ch) { 'O' -> '0'; 'I', 'L' -> '1'; else -> ch })
            if (v < 0) return null
            held = (held shl 5) or v; bits += 5
            if (bits >= 8) { out.write(held shr (bits - 8)); bits -= 8; held = held and ((1 shl bits) - 1) }
        }
        return out.toByteArray()
    }
}

@Serializable
data class SentChannel(val id: String, val name: String = "", val avatar: String? = null, /** Seconds since 1970. */ val at: Long = 0)

@Serializable
data class TransferMessage(
    /** "hello", "add" or "took" from the device that scanned; "ok" in every answer. */
    val op: String,
    val name: String = "",
    val tv: Boolean = false,
    val subs: List<SentChannel> = emptyList(),
    val added: Int = 0,
)

/** What both sides do alike: the lock on each message, and what is accepted from the other. */
internal class TransferWire(key: ByteArray) {
    private val secret = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest("bbm-tube transfer 1".toByteArray() + key), "AES")

    fun lock(plain: ByteArray, from: String, nonce: ByteArray = ByteArray(12).also { SecureRandom().nextBytes(it) }): ByteArray =
        nonce + Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, secret, GCMParameterSpec(128, nonce)); updateAAD(from.toByteArray()); doFinal(plain) }

    fun unlock(sealed: ByteArray, from: String): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, sealed, 0, 12)); updateAAD(from.toByteArray()); doFinal(sealed, 12, sealed.size - 12) }

    fun send(to: Socket, m: TransferMessage, from: String) {
        val b = lock(json.encodeToString(TransferMessage.serializer(), m).toByteArray(), from)
        DataOutputStream(to.getOutputStream().buffered()).run { writeInt(b.size); write(b); flush() }
    }

    fun receive(socket: Socket, from: String): TransferMessage {
        val input = DataInputStream(socket.getInputStream().buffered())
        val size = input.readInt()
        if (size !in 29..MAX_BYTES) throw IOException("Not a BBM-Tube device")
        // Read bit by bit: a stranger's large number must not reserve memory for something never sent.
        val b = input.readExactly(size)
        return json.decodeFromString(TransferMessage.serializer(), unlock(b, from).toString(Charsets.UTF_8))
    }

    private fun DataInputStream.readExactly(size: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(minOf(size, 64 * 1024))
        val part = ByteArray(16 * 1024)
        while (out.size() < size) {
            val n = read(part, 0, minOf(part.size, size - out.size()))
            if (n < 0) throw java.io.EOFException()
            out.write(part, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_BYTES = 4 * 1024 * 1024
        const val GUEST = "guest"
        const val HOST = "host"
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}

object Transfer {
    private val channel = Regex("UC[0-9A-Za-z_-]{22}")
    private val pictures = Regex("https://[a-z0-9.-]+\\.(ggpht|googleusercontent|ytimg)\\.com/.*")
    private const val MOST = 10_000

    fun pack(subs: List<Subscription>): List<SentChannel> =
        subs.filter { channel.matches(it.channelId) }.take(MOST).map { SentChannel(it.channelId, it.name, it.avatar, it.subscribedAt / 1000) }

    /** Only what is really a channel gets in, with a picture only from YouTube's own servers. */
    fun unpack(sent: List<SentChannel>, now: Long = System.currentTimeMillis()): List<Subscription> =
        sent.asSequence().take(MOST).filter { channel.matches(it.id) }.distinctBy { it.id }.map {
            Subscription(
                channelUrl = SubscriptionFormats.channelUrl(it.id), channelId = it.id,
                name = it.name.filterNot(Char::isISOControl).trim().take(200).ifBlank { it.id },
                avatar = it.avatar?.takeIf { a -> a.length < 500 && pictures.matches(a) },
                subscribedAt = if (it.at > 0) (it.at * 1000).coerceIn(1, now) else now,
            )
        }.toList()

    fun cleanName(name: String) = name.filterNot(Char::isISOControl).trim().take(40)

    /** The channels of [a] that are not in [b]. */
    fun missing(a: List<Subscription>, b: List<Subscription>): List<Subscription> { val have = b.mapTo(HashSet()) { it.channelId }; return a.filter { it.channelId !in have } }
}

/** What the other device did, for the page that shows the code. */
sealed interface TransferEvent {
    val device: String
    data class Joined(override val device: String) : TransferEvent
    /** Channels came in from it. */
    data class Received(override val device: String, val added: Int) : TransferEvent
    /** It took channels from here. */
    data class Given(override val device: String, val added: Int) : TransferEvent
}

/** The device that shows the code. It listens only while that page is open. */
class TransferHost(
    address: InetAddress, private val name: String, private val tv: Boolean,
    private val mine: suspend () -> List<Subscription>, private val add: suspend (List<Subscription>) -> Int, private val onEvent: (TransferEvent) -> Unit,
) : AutoCloseable {
    private val server = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(address, 0), 8) }
    val code = TransferCode.new(address, server.localPort)
    private val wire = TransferWire(code.key)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val places = Semaphore(4)

    init {
        scope.launch {
            while (!server.isClosed) {
                val s = try { server.accept() } catch (_: IOException) { break }
                if (!places.tryAcquire()) { runCatching { s.close() }; continue }
                launch { try { s.use { answer(it) } } catch (_: Exception) { /* not our app, or the wrong code */ } finally { places.release() } }
            }
        }
    }

    private suspend fun answer(s: Socket) {
        s.soTimeout = 6_000
        val m = wire.receive(s, TransferWire.GUEST)
        val device = Transfer.cleanName(m.name).ifBlank { "The other device" }
        when (m.op) {
            "hello" -> { wire.send(s, TransferMessage("ok", name, tv, Transfer.pack(mine())), TransferWire.HOST); onEvent(TransferEvent.Joined(device)) }
            "add" -> { val n = add(Transfer.unpack(m.subs)); wire.send(s, TransferMessage("ok", name, tv, added = n), TransferWire.HOST); onEvent(TransferEvent.Received(device, n)) }
            "took" -> { wire.send(s, TransferMessage("ok", name, tv), TransferWire.HOST); onEvent(TransferEvent.Given(device, m.added.coerceIn(0, 100_000))) }
        }
    }

    override fun close() { scope.cancel(); runCatching { server.close() } }
}

/** What was found at the other end of a code. */
class TransferPeer(val name: String, val tv: Boolean, val subs: List<Subscription>)

/** The device that scanned the code. [reach] prepares the connection, such as past a VPN. */
class TransferGuest(private val code: TransferCode, private val name: String, private val reach: List<(Socket) -> Unit> = listOf({})) {
    private val wire = TransferWire(code.key)

    private suspend fun ask(m: TransferMessage): TransferMessage = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for (way in reach) {
            val s = Socket()
            try {
                way(s)
                s.connect(InetSocketAddress(code.address, code.port), 5_000)
            } catch (e: Exception) { runCatching { s.close() }; last = e; continue }
            return@withContext s.use { it.soTimeout = 15_000; wire.send(it, m, TransferWire.GUEST); wire.receive(it, TransferWire.HOST) }
        }
        throw last ?: IOException("No connection")
    }

    suspend fun hello(): TransferPeer = ask(TransferMessage("hello", name)).let { TransferPeer(Transfer.cleanName(it.name).ifBlank { "The other device" }, it.tv, Transfer.unpack(it.subs)) }
    suspend fun give(subs: List<Subscription>): Int = ask(TransferMessage("add", name, subs = Transfer.pack(subs))).added
    suspend fun took(added: Int) { ask(TransferMessage("took", name, added = added)) }
}
