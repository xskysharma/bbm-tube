package com.streamtube.app

import android.graphics.Bitmap
import com.streamtube.app.data.db.Subscription
import com.streamtube.app.data.transfer.SentChannel
import com.streamtube.app.data.transfer.Transfer
import com.streamtube.app.data.transfer.TransferCode
import com.streamtube.app.data.transfer.TransferEvent
import com.streamtube.app.data.transfer.TransferGuest
import com.streamtube.app.data.transfer.TransferHost
import com.streamtube.app.data.transfer.TransferWire
import com.streamtube.app.ui.transfer.readCode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransferTest {
    private val here = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private fun channel(n: Int): Subscription { val id = "UC" + n.toString().padStart(22, 'a'); return Subscription("https://www.youtube.com/channel/$id", id, "Channel $n", null, 1_700_000_000_000 + n * 1000L) }

    private class Device(vararg s: Subscription) {
        val subs = CopyOnWriteArrayList(s.toList())
        fun add(l: List<Subscription>): Int { val new = Transfer.missing(l, subs); subs += new; return new.size }
    }

    private fun host(d: Device, events: MutableList<TransferEvent> = CopyOnWriteArrayList()) = TransferHost(here, "Living room TV", true, { d.subs }, { d.add(it) }) { events += it }

    @Test fun channelsMoveBothWaysAndNothingIsLost() = runBlocking {
        val tv = Device(channel(1), channel(2)); val phone = Device(channel(2), channel(3))
        val events = CopyOnWriteArrayList<TransferEvent>()
        host(tv, events).use { h ->
            val guest = TransferGuest(TransferCode.read(h.code.link, allowLoopback = true)!!, "My phone")
            val peer = guest.hello()
            assertEquals("Living room TV", peer.name); assertTrue(peer.tv); assertEquals(2, peer.subs.size)
            assertEquals(channel(1), peer.subs[0]) // the day it was followed too
            assertEquals(1, guest.give(Transfer.missing(phone.subs, peer.subs)))
            assertEquals(1, phone.add(peer.subs)); guest.took(1)
            assertEquals(0, guest.give(phone.subs)) // a second time adds nothing
        }
        assertEquals(phone.subs.map { it.channelId }.toSet(), tv.subs.map { it.channelId }.toSet())
        assertEquals(3, tv.subs.size)
        assertTrue(TransferEvent.Received("My phone", 1) in events && TransferEvent.Given("My phone", 1) in events)
    }

    @Test fun aStrangerWithoutTheCodeGetsNothing() = runBlocking {
        val d = Device(channel(1)); val events = CopyOnWriteArrayList<TransferEvent>()
        host(d, events).use { h ->
            val wrong = TransferCode(here, h.code.port, ByteArray(10))
            assertTrue(runCatching { TransferGuest(wrong, "Stranger").give(listOf(channel(9))) }.isFailure)
            Socket(here, h.code.port).use { it.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".toByteArray()); assertEquals(-1, it.getInputStream().read()) }
            // It goes on working for the right one.
            assertEquals(1, TransferGuest(h.code, "Phone").hello().subs.size)
        }
        assertEquals(1, d.subs.size); assertEquals(1, events.size)
    }

    @Test fun nothingListensOnceThePageIsClosed() = runBlocking {
        val h = host(Device()); val code = h.code; h.close()
        assertTrue(runCatching { TransferGuest(code, "Phone").hello() }.isFailure)
    }

    /** The desktop app has the same numbers in its own test: desktop/src/transfer.rs. */
    @Test fun codeAndLockAreTheSameAsOnTheDesktop() {
        val key = ByteArray(10) { (it + 1).toByte() }
        val code = TransferCode(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 20)), 40123, key)
        assertEquals("R2M0254WQC0G40R40M30E20918", code.text)
        val sealed = TransferWire(key).lock("hello".toByteArray(), TransferWire.GUEST, ByteArray(12))
        assertEquals("000000000000000000000000881106fd215e5eb78249aece9052b6e4579757a9c5", sealed.joinToString("") { "%02x".format(it) })
        assertArrayEquals("hello".toByteArray(), TransferWire(key).unlock(sealed, TransferWire.GUEST))
        // What the guest said can't be sent back to it as an answer.
        assertTrue(runCatching { TransferWire(key).unlock(sealed, TransferWire.HOST) }.isFailure)
    }

    @Test fun codesAreReadHoweverTheyAreTyped() {
        val code = TransferCode.new(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 7)), 50000)
        for (t in listOf(code.link, code.typed, code.text.lowercase(), code.text.chunked(5).joinToString("-"))) assertArrayEquals(code.key, TransferCode.read(t)!!.key)
        assertNull(TransferCode.read("https://example.com"))
        assertNull(TransferCode.read(code.text.dropLast(2)))
        // Never to an address on the internet, whatever a code or link says.
        assertNull(TransferCode.read(TransferCode.new(InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8)), 50000).link))
        assertNull(TransferCode.read(TransferCode.new(here, 50000).link))
    }

    @Test fun onlyRealChannelsGetIn() {
        val id = channel(1).channelId
        val got = Transfer.unpack(listOf(SentChannel("../../etc"), SentChannel(id, "A\u0000\nB", "http://192.168.0.1/x"), SentChannel(id, "Again"), SentChannel(channel(2).channelId, "", "https://yt3.ggpht.com/a=s88", 99_999_999_999)), now = 5_000)
        assertEquals(2, got.size)
        assertEquals("AB", got[0].name); assertNull(got[0].avatar)
        assertEquals(got[1].channelId, got[1].name); assertEquals("https://yt3.ggpht.com/a=s88", got[1].avatar); assertEquals(5_000, got[1].subscribedAt)
    }

    @Test fun theCodeIsReadFromAPicture() {
        val link = TransferCode.new(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 0, 2)), 45678).link
        val m = com.google.zxing.qrcode.QRCodeWriter().encode(link, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0, mapOf(com.google.zxing.EncodeHintType.MARGIN to 0))
        for (light in listOf(false, true)) {
            val b = Bitmap.createBitmap(900, 700, Bitmap.Config.ARGB_8888)
            for (y in 0 until 700) for (x in 0 until 900) {
                val cx = (x - 200) / 11; val cy = (y - 120) / 11
                val dark = x >= 200 && y >= 120 && cx < m.width && cy < m.height && m.get(cx, cy)
                b.setPixel(x, y, if (dark != light) 0xFF202020.toInt() else 0xFFE8E8E8.toInt())
            }
            assertEquals(link, readCode(b))
        }
    }
}
