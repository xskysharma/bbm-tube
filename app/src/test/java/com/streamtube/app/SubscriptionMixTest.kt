package com.streamtube.app

import androidx.test.core.app.ApplicationProvider
import com.streamtube.app.data.LibraryRepository
import com.streamtube.app.data.PersonalFeed
import com.streamtube.app.data.SubscriptionMix
import com.streamtube.app.data.account.AccountRepository
import com.streamtube.app.data.account.MemorySecureStore
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.FeedVideo
import com.streamtube.app.data.db.Subscription
import com.streamtube.app.data.model.VideoItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class SubscriptionMixTest {
    private val now = System.currentTimeMillis()
    private val day = 86_400_000L
    private fun sub(id: String, daysAgo: Long = 100) = Subscription(id, id, "Name $id", null, subscribedAt = now - daysAgo * day)
    private fun video(ch: String, n: Int, daysAgo: Long, short: Boolean = false) = FeedVideo("$ch-$n", ch, "Name $ch", "Title $n", "", 300, 10, now - daysAgo * day, short)
    private fun v(id: String) = VideoItem(id = id, title = id, channelName = "Else", channelUrl = "else/$id")

    @Test fun oneBusyChannelDoesNotFillThePage() {
        val feed = (1..40).map { video("busy", it, 0) } + listOf("a", "b", "c", "d").flatMap { ch -> (1..5).map { video(ch, it, it.toLong()) } }
        val line = SubscriptionMix.line(feed, listOf("busy", "a", "b", "c", "d").map { sub(it) }, emptySet(), now = now, random = Random(1))
        assertTrue(line.take(20).toString(), line.take(20).count { it.channelUrl == "busy" } <= 6)
        line.take(20).zipWithNext { x, y -> assertNotEquals(x.channelUrl, y.channelUrl) }
        assertEquals(setOf("busy", "a", "b", "c", "d"), line.take(8).map { it.channelUrl }.toSet())
    }

    @Test fun leavesOutWatchedShortsAndWhatIsStillToCome() {
        val feed = listOf(video("a", 1, 1), video("a", 2, 1), video("a", 3, 1, short = true), video("a", 4, -2), video("gone", 1, 1))
        assertEquals(listOf("a-2"), SubscriptionMix.line(feed, listOf(sub("a")), setOf("a-1"), now = now).map { it.id })
    }

    @Test fun aChannelJustFollowedAndOneWatchedOftenComeFirst() {
        val feed = listOf("old", "new", "loved").flatMap { ch -> (1..6).map { video(ch, it, 3) } }
        val line = SubscriptionMix.line(feed, listOf(sub("old"), sub("new", 0), sub("loved")), emptySet(), mapOf("loved" to 30), now, Random(2))
        assertEquals(setOf("new", "loved"), line.take(2).map { it.channelUrl }.toSet())
    }

    @Test fun aChannelThatRarelyUploadsIsStillSeen() {
        val feed = (1..5).map { video("rare", it, 200L + it) }
        assertEquals(2, SubscriptionMix.line(feed, listOf(sub("rare")), emptySet(), now = now).size)
        assertEquals("all of it when just followed", 5, SubscriptionMix.line(feed, listOf(sub("rare", 1)), emptySet(), now = now).size)
    }

    @Test fun everySecondVideoOnEveryPageOfHome() = runBlocking {
        val db = AppDatabase.build(ApplicationProvider.getApplicationContext<StreamTubeApp>(), inMemory = true)
        try {
            for (ch in listOf("a", "b", "c", "d", "e")) { db.subscriptions().upsert(sub(ch)); db.feed().upsert((1..15).map { video(ch, it, it.toLong()) }) }
            var asked = 0; var collected = 0
            val home = PersonalFeed(db, AccountRepository(MemorySecureStore()), related = { id -> asked++; (1..12).map { v("$id/$it") } }, search = { emptyList() }, random = Random(3), every = { 2 }, collect = { collected++ })
            val first = home.first().map { it as VideoItem }
            assertTrue("nothing was watched, so it follows on from the channels", asked > 0 && collected > 0)
            val second = home.next().map { it as VideoItem }
            for (page in listOf(first, second)) {
                val top = page.take(8)
                assertEquals(page.map { it.id }.toString(), 4, top.count { !it.channelUrl.startsWith("else/") })
            }
            assertTrue((first + second).map { it.id }.let { it.size == it.toSet().size })
            // Leaving a channel takes its videos out of the next build.
            db.subscriptions().delete("a"); db.feed().pruneUnsubscribed()
            assertTrue(home.first().none { (it as VideoItem).channelUrl == "a" })
        } finally { db.close() }
    }

    @Test fun followingAgainKeepsTheDay() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<StreamTubeApp>()
        val db = AppDatabase.build(app, inMemory = true)
        try {
            db.subscriptions().upsert(sub("https://www.youtube.com/channel/UCx", 90).copy(avatar = "pic"))
            LibraryRepository(db, app.container.settings).subscribe("https://www.youtube.com/channel/UCx", "New name", null)
            val s = db.subscriptions().list().single()
            assertEquals("New name", s.name); assertEquals("pic", s.avatar)
            assertTrue(now - s.subscribedAt > 80 * day)
        } finally { db.close() }
    }
}
